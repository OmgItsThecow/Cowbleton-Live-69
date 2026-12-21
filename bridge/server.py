# Ableton Macro Control — WebSocket Bridge + UDP Discovery
# Connects to AbletonOSC (UDP 11000/11001) or runs in --mock mode for testing.
import argparse
import asyncio
import json
import logging
import os
import socket
import sys
from pathlib import Path
from typing import Dict, Any, List, Set

import websockets
from websockets.server import WebSocketServerProtocol

logging.basicConfig(level=logging.INFO, format="[%(levelname)s] %(message)s")
log = logging.getLogger("bridge")

DISCOVERY_PORT = 8766
WS_PORT = 8765
ABLETON_OSC_HOST = "127.0.0.1"
ABLETON_OSC_SEND_PORT = 11000
ABLETON_OSC_RECV_PORT = 11001
DISCOVERY_MAGIC = b"ABLETON_MACRO_DISCOVER"


def scan_installed_plugins(limit: int = 80) -> List[Dict[str, str]]:
    """Scan standard OS folders for installed VST3/VST2/AU plugins."""
    plugin_dirs: List[Path] = []
    if sys.platform == "win32":
        program_files = Path(os.environ.get("ProgramFiles", r"C:\Program Files"))
        common_files = Path(os.environ.get("CommonProgramFiles", r"C:\Program Files\Common Files"))
        plugin_dirs.extend([
            common_files / "VST3",
            program_files / "VSTPlugins",
            program_files / "Steinberg" / "VSTPlugins",
        ])
    elif sys.platform == "darwin":
        home = Path.home()
        plugin_dirs.extend([
            Path("/Library/Audio/Plug-Ins/VST3"),
            Path("/Library/Audio/Plug-Ins/Components"),
            Path("/Library/Audio/Plug-Ins/VST"),
            home / "Library/Audio/Plug-Ins/VST3",
            home / "Library/Audio/Plug-Ins/Components",
        ])
    else:
        home = Path.home()
        plugin_dirs.extend([
            Path("/usr/lib/vst3"),
            Path("/usr/local/lib/vst3"),
            home / ".vst3",
            home / ".vst",
        ])

    exts = {".vst3", ".dll", ".component", ".vst"}
    seen: Set[str] = set()
    found: List[Dict[str, str]] = []

    for base in plugin_dirs:
        if not base.exists() or not base.is_dir():
            continue
        try:
            for entry in base.rglob("*"):
                if entry.suffix.lower() in exts:
                    name = entry.stem
                    key = name.lower()
                    if key in seen:
                        continue
                    seen.add(key)
                    tag = entry.suffix.lstrip(".").upper()
                    found.append({"name": f"{name} ({tag})", "category": "Plugin"})
                    if len(found) >= limit:
                        return sorted(found, key=lambda d: d["name"].lower())
        except Exception as exc:
            log.debug(f"Plugin scan skipped {base}: {exc}")

    return sorted(found, key=lambda d: d["name"].lower())


def build_mock_state() -> Dict[str, Any]:
    return {
        "is_playing": False,
        "tempo": 124.0,
        "master_volume": 0.85,
        "cue_volume": 0.80,
        "selected_track": 0,
        "selected_device": 0,
        "scenes": [
            {"index": 0, "name": "Intro"},
            {"index": 1, "name": "Verse"},
            {"index": 2, "name": "Drop"},
            {"index": 3, "name": "Outro"},
        ],
        "available_devices": [
            {"name": "EQ Eight", "category": "FX"},
            {"name": "Compressor", "category": "FX"},
            {"name": "Reverb", "category": "FX"},
            {"name": "Delay", "category": "FX"},
            {"name": "Echo", "category": "FX"},
            {"name": "Saturator", "category": "FX"},
            {"name": "Auto Filter", "category": "FX"},
            {"name": "Drum Buss", "category": "FX"},
            {"name": "Wavetable", "category": "Instrumento"},
            {"name": "Operator", "category": "Instrumento"},
            {"name": "Analog", "category": "Instrumento"},
            {"name": "Serum (VST3)", "category": "Plugin"},
            {"name": "Valhalla VintageVerb", "category": "Plugin"},
            {"name": "FabFilter Pro-Q 3", "category": "Plugin"},
        ],
        "tracks": [
            {
                "index": 0,
                "name": "Lead Synth",
                "type": "midi",
                "color": "#D946EF",
                "volume": 0.80,
                "pan": 0.0,
                "send_a": 0.25,
                "send_b": 0.15,
                "mute": False,
                "solo": False,
                "arm": False,
                "clips": [
                    {"slot": 0, "name": "Pad Intro", "state": "stopped"},
                    {"slot": 1, "name": "Arp A", "state": "playing"},
                    {"slot": 2, "name": "Lead Hook", "state": "stopped"},
                    {"slot": 3, "name": "Fade Out", "state": "stopped"},
                ],
                "devices": [
                    {
                        "index": 0,
                        "name": "Audio Effect Rack",
                        "enabled": True,
                        "params": [
                            {"index": 1, "name": "Cutoff", "value": 0.65, "min": 0.0, "max": 1.0, "display": "2.4 kHz"},
                            {"index": 2, "name": "Resonance", "value": 0.30, "min": 0.0, "max": 1.0, "display": "30%"},
                            {"index": 3, "name": "Drive", "value": 0.45, "min": 0.0, "max": 1.0, "display": "4.5 dB"},
                            {"index": 4, "name": "Reverb", "value": 0.25, "min": 0.0, "max": 1.0, "display": "25%"},
                            {"index": 5, "name": "Delay Mix", "value": 0.18, "min": 0.0, "max": 1.0, "display": "18%"},
                            {"index": 6, "name": "Delay FB", "value": 0.40, "min": 0.0, "max": 1.0, "display": "40%"},
                            {"index": 7, "name": "Chorus", "value": 0.12, "min": 0.0, "max": 1.0, "display": "12%"},
                            {"index": 8, "name": "Width", "value": 0.75, "min": 0.0, "max": 1.0, "display": "150%"},
                        ],
                    },
                    {
                        "index": 1,
                        "name": "Echo",
                        "enabled": True,
                        "params": [
                            {"index": 1, "name": "Dry/Wet", "value": 0.35, "min": 0.0, "max": 1.0, "display": "35%"},
                            {"index": 2, "name": "Feedback", "value": 0.50, "min": 0.0, "max": 1.0, "display": "50%"},
                            {"index": 3, "name": "Filter", "value": 0.70, "min": 0.0, "max": 1.0, "display": "4.1 kHz"},
                            {"index": 4, "name": "Mod Depth", "value": 0.15, "min": 0.0, "max": 1.0, "display": "15%"},
                        ],
                    },
                ],
            },
            {
                "index": 1,
                "name": "Bass",
                "type": "midi",
                "color": "#22D3EE",
                "volume": 0.85,
                "pan": 0.0,
                "send_a": 0.10,
                "send_b": 0.0,
                "mute": False,
                "solo": False,
                "arm": False,
                "clips": [
                    {"slot": 0, "name": "", "state": "empty"},
                    {"slot": 1, "name": "Sub Pulse", "state": "playing"},
                    {"slot": 2, "name": "Drop Bass", "state": "stopped"},
                    {"slot": 3, "name": "", "state": "empty"},
                ],
                "devices": [
                    {
                        "index": 0,
                        "name": "Bass FX Rack",
                        "enabled": True,
                        "params": [
                            {"index": 1, "name": "Sub Gain", "value": 0.80, "min": 0.0, "max": 1.0, "display": "+2.0 dB"},
                            {"index": 2, "name": "Saturation", "value": 0.40, "min": 0.0, "max": 1.0, "display": "40%"},
                            {"index": 3, "name": "LP Filter", "value": 0.55, "min": 0.0, "max": 1.0, "display": "420 Hz"},
                            {"index": 4, "name": "Sidechain", "value": 0.60, "min": 0.0, "max": 1.0, "display": "60%"},
                        ],
                    }
                ],
            },
            {
                "index": 2,
                "name": "Drums",
                "type": "audio",
                "color": "#10E8A8",
                "volume": 0.90,
                "pan": 0.0,
                "send_a": 0.20,
                "send_b": 0.30,
                "mute": False,
                "solo": False,
                "arm": False,
                "clips": [
                    {"slot": 0, "name": "Hats", "state": "stopped"},
                    {"slot": 1, "name": "Groove A", "state": "playing"},
                    {"slot": 2, "name": "Full Kit", "state": "stopped"},
                    {"slot": 3, "name": "Break", "state": "stopped"},
                ],
                "devices": [
                    {
                        "index": 0,
                        "name": "Drum Buss",
                        "enabled": True,
                        "params": [
                            {"index": 1, "name": "Drive", "value": 0.30, "min": 0.0, "max": 1.0, "display": "30%"},
                            {"index": 2, "name": "Crunch", "value": 0.20, "min": 0.0, "max": 1.0, "display": "20%"},
                            {"index": 3, "name": "Boom", "value": 0.45, "min": 0.0, "max": 1.0, "display": "45%"},
                            {"index": 4, "name": "Dry/Wet", "value": 0.85, "min": 0.0, "max": 1.0, "display": "85%"},
                        ],
                    }
                ],
            },
        ],
    }


def build_empty_state() -> Dict[str, Any]:
    return {
        "is_playing": False,
        "tempo": 120.0,
        "master_volume": 0.85,
        "cue_volume": 0.85,
        "selected_track": 0,
        "selected_device": 0,
        "scenes": [],
        "available_devices": [
            {"name": "EQ Eight", "category": "FX"},
            {"name": "Compressor", "category": "FX"},
            {"name": "Reverb", "category": "FX"},
            {"name": "Delay", "category": "FX"},
            {"name": "Echo", "category": "FX"},
            {"name": "Saturator", "category": "FX"},
            {"name": "Auto Filter", "category": "FX"},
            {"name": "Drum Buss", "category": "FX"},
            {"name": "Wavetable", "category": "Instrumento"},
            {"name": "Operator", "category": "Instrumento"},
            {"name": "Analog", "category": "Instrumento"},
        ],
        "tracks": [],
    }


class AbletonBridge:
    def __init__(self, mock: bool = False, host_name: str = "Ableton-PC", ws_port: int = WS_PORT, pin: str = ""):
        self.mock = mock
        self.host_name = host_name
        self.ws_port = ws_port
        self.pin = pin.strip()
        self.clients: Set[WebSocketServerProtocol] = set()
        self.state: Dict[str, Any] = build_mock_state() if mock else build_empty_state()
        self._state_broadcast_task = None
        self._state_dirty = False
        installed = scan_installed_plugins()
        if installed:
            existing_names = {d["name"].lower() for d in self.state["available_devices"]}
            for plugin in installed:
                if plugin["name"].lower() not in existing_names:
                    self.state["available_devices"].append(plugin)
            log.info(f"Detected {len(installed)} installed plugins")
        self.osc_client = None
        self.osc_server_transport = None

        if not self.mock:
            try:
                from pythonosc.udp_client import SimpleUDPClient
                self.osc_client = SimpleUDPClient(ABLETON_OSC_HOST, ABLETON_OSC_SEND_PORT)
                log.info(f"OSC client ready -> {ABLETON_OSC_HOST}:{ABLETON_OSC_SEND_PORT}")
            except ImportError:
                log.warning("python-osc not installed. Falling back to --mock mode.")
                self.mock = True
                self.state = build_mock_state()

    def schedule_state_broadcast(self, delay: float = 0.05):
        """Coalesce bursts of OSC state replies into a single WebSocket snapshot."""
        self._state_dirty = True
        if self._state_broadcast_task is not None and not self._state_broadcast_task.done():
            return

        async def _flush():
            await asyncio.sleep(delay)
            if self._state_dirty:
                self._state_dirty = False
                await self.broadcast({"type": "state", "data": self.state})

        self._state_broadcast_task = asyncio.create_task(_flush())

    async def start_osc_listener(self):
        if self.mock or not self.osc_client:
            return
        from pythonosc.dispatcher import Dispatcher
        from pythonosc.osc_server import AsyncIOOSCUDPServer

        dispatcher = Dispatcher()
        dispatcher.map("/live/device/get/parameter/value", self._on_osc_param_value)
        dispatcher.map("/live/song/get/tempo", self._on_osc_tempo)
        dispatcher.map("/live/song/get/is_playing", self._on_osc_is_playing)
        dispatcher.map("/live/song/get/num_tracks", self._on_osc_num_tracks)
        dispatcher.map("/live/song/get/num_scenes", self._on_osc_num_scenes)
        dispatcher.map("/live/scene/get/name", self._on_osc_scene_name)
        dispatcher.map("/live/track/get/name", self._on_osc_track_name)
        dispatcher.map("/live/track/get/color", self._on_osc_track_color)
        dispatcher.map("/live/track/get/has_midi_input", self._on_osc_track_has_midi)
        dispatcher.map("/live/track/get/volume", self._on_osc_track_volume)
        dispatcher.map("/live/track/get/panning", self._on_osc_track_pan)
        dispatcher.map("/live/track/get/mute", self._on_osc_track_mute)
        dispatcher.map("/live/track/get/solo", self._on_osc_track_solo)
        dispatcher.map("/live/track/get/arm", self._on_osc_track_arm)
        dispatcher.map("/live/track/get/send", self._on_osc_track_send)
        dispatcher.map("/live/track/get/playing_slot_index", self._on_osc_playing_slot)
        dispatcher.map("/live/track/get/fired_slot_index", self._on_osc_fired_slot)
        dispatcher.map("/live/track/get/clips/name", self._on_osc_clips_name)
        dispatcher.map("/live/clip_slot/get/has_clip", self._on_osc_clip_has_clip)
        dispatcher.map("/live/track/get/devices/name", self._on_osc_device_names)
        dispatcher.map("/live/device/get/parameters/name", self._on_osc_param_names)
        dispatcher.map("/live/device/get/parameters/value", self._on_osc_param_values)

        self._listened_tracks: Set[int] = set()
        self._song_listeners_started = False

        loop = asyncio.get_running_loop()
        server = AsyncIOOSCUDPServer((ABLETON_OSC_HOST, ABLETON_OSC_RECV_PORT), dispatcher, loop)
        self.osc_server_transport, _ = await server.create_serve_endpoint()
        log.info(f"OSC listener ready on {ABLETON_OSC_HOST}:{ABLETON_OSC_RECV_PORT}")
        self.request_full_sync()

    def request_full_sync(self):
        if self.mock or not self.osc_client:
            return
        if not getattr(self, "_song_listeners_started", False):
            self.osc_client.send_message("/live/song/start_listen/tempo", [])
            self.osc_client.send_message("/live/song/start_listen/is_playing", [])
            self._song_listeners_started = True
        self.osc_client.send_message("/live/song/get/tempo", [])
        self.osc_client.send_message("/live/song/get/is_playing", [])
        self.osc_client.send_message("/live/song/get/num_tracks", [])
        self.osc_client.send_message("/live/song/get/num_scenes", [])
        log.info("Requested full sync from AbletonOSC")

    def _ensure_track(self, track_idx: int) -> Dict[str, Any]:
        while len(self.state["tracks"]) <= track_idx:
            i = len(self.state["tracks"])
            self.state["tracks"].append({
                "index": i,
                "name": f"Track {i + 1}",
                "type": "midi",
                "color": "#9B6BFF",
                "volume": 0.85,
                "pan": 0.0,
                "send_a": 0.0,
                "send_b": 0.0,
                "mute": False,
                "solo": False,
                "arm": False,
                "clips": [],
                "devices": [],
            })
        return self.state["tracks"][track_idx]

    def _on_osc_num_scenes(self, address, *args):
        if not args:
            return
        num_scenes = min(max(0, int(args[0])), 16)
        self.state["scenes"] = [
            {"index": i, "name": f"Scene {i + 1}"}
            for i in range(num_scenes)
        ]
        for i in range(num_scenes):
            self.osc_client.send_message("/live/scene/get/name", [i])
        self.schedule_state_broadcast()

    def _on_osc_scene_name(self, address, *args):
        if len(args) < 2:
            return
        scene_idx = int(args[0])
        name = str(args[1]).strip() or f"Scene {scene_idx + 1}"
        while len(self.state["scenes"]) <= scene_idx:
            idx = len(self.state["scenes"])
            self.state["scenes"].append({"index": idx, "name": f"Scene {idx + 1}"})
        self.state["scenes"][scene_idx]["name"] = name
        self.schedule_state_broadcast()

    def _on_osc_num_tracks(self, address, *args):
        if not args:
            return
        num_tracks = max(0, int(args[0]))
        if len(self.state["tracks"]) > num_tracks:
            self.state["tracks"] = self.state["tracks"][:num_tracks]
        listened = getattr(self, "_listened_tracks", set())
        # Prune listeners for tracks removed from the set
        stale = {i for i in listened if i >= num_tracks}
        for i in stale:
            self.osc_client.send_message("/live/track/stop_listen/playing_slot_index", [i])
            self.osc_client.send_message("/live/track/stop_listen/fired_slot_index", [i])
        listened -= stale
        for i in range(num_tracks):
            self._ensure_track(i)
            self.osc_client.send_message("/live/track/get/name", [i])
            self.osc_client.send_message("/live/track/get/color", [i])
            self.osc_client.send_message("/live/track/get/has_midi_input", [i])
            self.osc_client.send_message("/live/track/get/volume", [i])
            self.osc_client.send_message("/live/track/get/panning", [i])
            self.osc_client.send_message("/live/track/get/mute", [i])
            self.osc_client.send_message("/live/track/get/solo", [i])
            self.osc_client.send_message("/live/track/get/arm", [i])
            self.osc_client.send_message("/live/track/get/send", [i, 0])
            self.osc_client.send_message("/live/track/get/send", [i, 1])
            self.osc_client.send_message("/live/track/get/clips/name", [i])
            self.osc_client.send_message("/live/track/get/playing_slot_index", [i])
            self.osc_client.send_message("/live/track/get/fired_slot_index", [i])
            self.osc_client.send_message("/live/track/get/devices/name", [i])
            if i not in listened:
                self.osc_client.send_message("/live/track/start_listen/playing_slot_index", [i])
                self.osc_client.send_message("/live/track/start_listen/fired_slot_index", [i])
                listened.add(i)
        self._listened_tracks = listened
        self.schedule_state_broadcast()

    def _on_osc_track_name(self, address, *args):
        if len(args) < 2:
            return
        track = self._ensure_track(int(args[0]))
        track["name"] = str(args[1])
        self.schedule_state_broadcast()

    def _on_osc_track_has_midi(self, address, *args):
        if len(args) < 2:
            return
        track = self._ensure_track(int(args[0]))
        track["type"] = "midi" if bool(args[1]) else "audio"
        self.schedule_state_broadcast()

    def _on_osc_track_send(self, address, *args):
        if len(args) < 3:
            return
        track_idx, send_idx, val = int(args[0]), int(args[1]), float(args[2])
        track = self._ensure_track(track_idx)
        field = "send_a" if send_idx == 0 else "send_b" if send_idx == 1 else None
        if field is None:
            return
        track[field] = val
        asyncio.create_task(self.broadcast({"type": "mixer_updated", "track": track_idx, "field": field, "value": val}))

    def _on_osc_playing_slot(self, address, *args):
        if len(args) < 2:
            return
        track_idx, slot_idx = int(args[0]), int(args[1])
        track = self._ensure_track(track_idx)
        for clip in track.get("clips", []):
            if clip["state"] == "empty":
                continue
            if clip["slot"] == slot_idx:
                clip["state"] = "playing"
            elif clip["state"] == "playing":
                clip["state"] = "stopped"
        self.schedule_state_broadcast()

    def _on_osc_fired_slot(self, address, *args):
        if len(args) < 2:
            return
        track_idx, slot_idx = int(args[0]), int(args[1])
        track = self._ensure_track(track_idx)
        for clip in track.get("clips", []):
            if clip["state"] == "empty":
                continue
            if slot_idx >= 0 and clip["slot"] == slot_idx:
                clip["state"] = "triggered"
            elif clip["state"] == "triggered":
                clip["state"] = "stopped"
        self.schedule_state_broadcast()

    def _on_osc_track_color(self, address, *args):
        if len(args) < 2:
            return
        track = self._ensure_track(int(args[0]))
        try:
            rgb = int(args[1]) & 0xFFFFFF
            track["color"] = f"#{rgb:06X}"
        except (TypeError, ValueError):
            return
        self.schedule_state_broadcast()

    def _on_osc_clips_name(self, address, *args):
        if len(args) < 1:
            return
        track_idx = int(args[0])
        names = args[1:17]
        track = self._ensure_track(track_idx)
        existing_states = {c["slot"]: c.get("state", "stopped") for c in track.get("clips", [])}
        existing_names = {c["slot"]: c.get("name", "") for c in track.get("clips", [])}
        clips = []
        for slot, raw_name in enumerate(names):
            name = str(raw_name).strip() if raw_name is not None else ""
            if name:
                state = existing_states.get(slot, "stopped")
                if state == "empty":
                    state = "stopped"
                clips.append({"slot": slot, "name": name, "state": state})
            else:
                # Preserve existing non-empty state until has_clip confirms empty vs unnamed clip
                prev_state = existing_states.get(slot, "empty")
                prev_name = existing_names.get(slot, "") if prev_state != "empty" else ""
                clips.append({"slot": slot, "name": prev_name, "state": prev_state})
                if self.osc_client:
                    self.osc_client.send_message("/live/clip_slot/get/has_clip", [track_idx, slot])
        track["clips"] = clips
        self.schedule_state_broadcast()

    def _on_osc_clip_has_clip(self, address, *args):
        if len(args) < 3:
            return
        track_idx, slot_idx, has_clip = int(args[0]), int(args[1]), bool(args[2])
        track = self._ensure_track(track_idx)
        clips = track.setdefault("clips", [])
        target = next((c for c in clips if c["slot"] == slot_idx), None)
        if target is None:
            target = {"slot": slot_idx, "name": "", "state": "empty"}
            clips.append(target)
        if has_clip:
            if not target["name"]:
                target["name"] = f"Clip {slot_idx + 1}"
            if target["state"] == "empty":
                target["state"] = "stopped"
        else:
            target["name"] = ""
            target["state"] = "empty"
        self.schedule_state_broadcast()

    def _on_osc_track_volume(self, address, *args):
        if len(args) < 2:
            return
        track_idx, val = int(args[0]), float(args[1])
        self._ensure_track(track_idx)["volume"] = val
        asyncio.create_task(self.broadcast({"type": "mixer_updated", "track": track_idx, "field": "volume", "value": val}))

    def _on_osc_track_pan(self, address, *args):
        if len(args) < 2:
            return
        track_idx, val = int(args[0]), float(args[1])
        self._ensure_track(track_idx)["pan"] = val
        asyncio.create_task(self.broadcast({"type": "mixer_updated", "track": track_idx, "field": "pan", "value": val}))

    def _on_osc_track_mute(self, address, *args):
        if len(args) < 2:
            return
        track_idx, val = int(args[0]), bool(args[1])
        self._ensure_track(track_idx)["mute"] = val
        asyncio.create_task(self.broadcast({"type": "mixer_updated", "track": track_idx, "field": "mute", "value": val}))

    def _on_osc_track_solo(self, address, *args):
        if len(args) < 2:
            return
        track_idx, val = int(args[0]), bool(args[1])
        self._ensure_track(track_idx)["solo"] = val
        asyncio.create_task(self.broadcast({"type": "mixer_updated", "track": track_idx, "field": "solo", "value": val}))

    def _on_osc_track_arm(self, address, *args):
        if len(args) < 2:
            return
        track_idx, val = int(args[0]), bool(args[1])
        self._ensure_track(track_idx)["arm"] = val
        asyncio.create_task(self.broadcast({"type": "mixer_updated", "track": track_idx, "field": "arm", "value": val}))

    def _on_osc_param_value(self, address, *args):
        # Expected: track_idx, device_idx, param_idx, value
        if len(args) < 4:
            return
        track_idx, device_idx, param_idx, value = int(args[0]), int(args[1]), int(args[2]), float(args[3])
        display = f"{int(round(value * 100))}%"
        try:
            params = self.state["tracks"][track_idx]["devices"][device_idx]["params"]
            for p in params:
                if p["index"] == param_idx:
                    p["value"] = value
                    p["display"] = display
                    break
        except (IndexError, KeyError):
            pass
        asyncio.create_task(self.broadcast({
            "type": "param_updated",
            "track": track_idx,
            "device": device_idx,
            "param": param_idx,
            "value": value,
            "display": display,
        }))

    def _on_osc_tempo(self, address, *args):
        if args:
            self.state["tempo"] = float(args[0])
            asyncio.create_task(self.broadcast({"type": "tempo", "tempo": self.state["tempo"]}))

    def _on_osc_is_playing(self, address, *args):
        if args:
            self.state["is_playing"] = bool(args[0])
            asyncio.create_task(self.broadcast({"type": "transport", "is_playing": self.state["is_playing"]}))

    def _on_osc_device_names(self, address, *args):
        # Expected: track_idx, name1, name2, ...
        if len(args) < 1:
            return
        track_idx = int(args[0])
        names = [str(n) for n in args[1:]]
        track = self._ensure_track(track_idx)
        track["devices"] = [
            {"index": i, "name": name, "enabled": True, "params": []}
            for i, name in enumerate(names)
        ]
        for i in range(len(names)):
            self.request_device_sync(track_idx, i)
        self.schedule_state_broadcast()

    def _on_osc_param_names(self, address, *args):
        # Expected: track_idx, device_idx, name0 (Device On), name1, ...
        if len(args) < 3:
            return
        track_idx, device_idx = int(args[0]), int(args[1])
        names = [str(n) for n in args[2:]]
        try:
            dev = self.state["tracks"][track_idx]["devices"][device_idx]
            # Skip index 0 ("Device On") when exposing macros
            dev["params"] = [
                {"index": i, "name": name, "value": 0.0, "min": 0.0, "max": 1.0, "display": "0%"}
                for i, name in enumerate(names) if i > 0
            ][:16]
            self.schedule_state_broadcast()
        except (IndexError, KeyError):
            pass

    def _on_osc_param_values(self, address, *args):
        # Expected: track_idx, device_idx, val0, val1, ...
        if len(args) < 3:
            return
        track_idx, device_idx = int(args[0]), int(args[1])
        values = [float(v) for v in args[2:]]
        try:
            dev = self.state["tracks"][track_idx]["devices"][device_idx]
            if len(values) > 0:
                dev["enabled"] = values[0] >= 0.5
            for p in dev["params"]:
                idx = p["index"]
                if idx < len(values):
                    p["value"] = values[idx]
                    p["display"] = f"{int(round(values[idx] * 100))}%"
            self.schedule_state_broadcast()
        except (IndexError, KeyError):
            pass

    def request_device_sync(self, track_idx: int, device_idx: int):
        if self.mock or not self.osc_client:
            return
        self.osc_client.send_message("/live/device/get/parameters/name", [track_idx, device_idx])
        self.osc_client.send_message("/live/device/get/parameters/value", [track_idx, device_idx])

    async def broadcast(self, message: Dict[str, Any]):
        if not self.clients:
            return
        payload = json.dumps(message)
        await asyncio.gather(*(c.send(payload) for c in list(self.clients)), return_exceptions=True)

    async def handle_command(self, ws: WebSocketServerProtocol, data: Dict[str, Any]):
        cmd = data.get("type")

        if cmd == "get_state":
            if not self.mock:
                self.request_full_sync()
            await ws.send(json.dumps({"type": "state", "data": self.state}))
            return

        if cmd == "set_param":
            track_idx = int(data["track"])
            device_idx = int(data["device"])
            param_idx = int(data["param"])
            value = max(0.0, min(1.0, float(data["value"])))

            if not self.mock and self.osc_client:
                self.osc_client.send_message(
                    "/live/device/set/parameter/value",
                    [track_idx, device_idx, param_idx, value],
                )

            # Update cached state and fan out to all connected devices
            try:
                params = self.state["tracks"][track_idx]["devices"][device_idx]["params"]
                for p in params:
                    if p["index"] == param_idx:
                        p["value"] = value
                        p["display"] = f"{int(round(value * 100))}%"
                        break
            except (IndexError, KeyError):
                pass

            await self.broadcast({
                "type": "param_updated",
                "track": track_idx,
                "device": device_idx,
                "param": param_idx,
                "value": value,
                "display": f"{int(round(value * 100))}%",
            })
            return

        if cmd == "toggle_device":
            track_idx = int(data["track"])
            device_idx = int(data["device"])
            enabled = bool(data["enabled"])
            if not self.mock and self.osc_client:
                self.osc_client.send_message(
                    "/live/device/set/parameter/value",
                    [track_idx, device_idx, 0, 1.0 if enabled else 0.0],
                )
            try:
                self.state["tracks"][track_idx]["devices"][device_idx]["enabled"] = enabled
            except (IndexError, KeyError):
                pass
            await self.broadcast({
                "type": "device_toggled",
                "track": track_idx,
                "device": device_idx,
                "enabled": enabled,
            })
            return

        if cmd == "transport":
            action = data.get("action")
            if action == "play":
                self.state["is_playing"] = True
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/start_playing", [])
            elif action == "stop":
                self.state["is_playing"] = False
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/stop_playing", [])
            await self.broadcast({"type": "transport", "is_playing": self.state["is_playing"]})
            return

        if cmd == "set_tempo":
            bpm = max(20.0, min(999.0, float(data.get("tempo", 120.0))))
            self.state["tempo"] = bpm
            if not self.mock and self.osc_client:
                self.osc_client.send_message("/live/song/set/tempo", [bpm])
            await self.broadcast({"type": "tempo", "tempo": bpm})
            return

        if cmd == "tap_tempo":
            if not self.mock and self.osc_client:
                self.osc_client.send_message("/live/song/tap_tempo", [])
                self.osc_client.send_message("/live/song/get/tempo", [])
            return

        if cmd == "set_master":
            field = str(data.get("field", ""))
            value = max(0.0, min(1.0, float(data.get("value", 0.85))))
            if field == "volume":
                self.state["master_volume"] = value
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/master/set/volume", [value])
            elif field == "cue":
                self.state["cue_volume"] = value
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/set/cue_volume", [value])
            if not self.mock and not getattr(self, "_warned_master_osc", False):
                self._warned_master_osc = True
                log.info("Note: stock AbletonOSC does not expose master/cue volume without a Remote Script patch.")
            await self.broadcast({"type": "master_updated", "field": field, "value": value})
            return

        if cmd == "create_track":
            track_type = data.get("track_type", "midi")
            new_index = len(self.state["tracks"])
            default_name = f"{'MIDI' if track_type == 'midi' else 'Audio'} {new_index + 1}"
            name = (data.get("name") or default_name).strip() or default_name
            color = "#22D3EE" if track_type == "midi" else "#10E8A8"

            if not self.mock and self.osc_client:
                osc_addr = "/live/song/create_midi_track" if track_type == "midi" else "/live/song/create_audio_track"
                self.osc_client.send_message(osc_addr, [-1])
                self.osc_client.send_message("/live/track/set/name", [new_index, name])

            self.state["tracks"].append({
                "index": new_index,
                "name": name,
                "type": track_type,
                "color": color,
                "volume": 0.85,
                "pan": 0.0,
                "send_a": 0.0,
                "send_b": 0.0,
                "mute": False,
                "solo": False,
                "arm": False,
                "clips": [],
                "devices": [],
            })
            await self.broadcast({"type": "state", "data": self.state})
            return

        if cmd == "set_mixer":
            track_idx = int(data["track"])
            field = str(data["field"])
            value = data["value"]

            if not self.mock and self.osc_client:
                if field == "volume":
                    self.osc_client.send_message("/live/track/set/volume", [track_idx, float(value)])
                elif field == "pan":
                    self.osc_client.send_message("/live/track/set/panning", [track_idx, float(value)])
                elif field == "send_a":
                    self.osc_client.send_message("/live/track/set/send", [track_idx, 0, max(0.0, min(1.0, float(value)))])
                elif field == "send_b":
                    self.osc_client.send_message("/live/track/set/send", [track_idx, 1, max(0.0, min(1.0, float(value)))])
                elif field == "mute":
                    self.osc_client.send_message("/live/track/set/mute", [track_idx, int(bool(value))])
                elif field == "solo":
                    self.osc_client.send_message("/live/track/set/solo", [track_idx, int(bool(value))])
                elif field == "arm":
                    self.osc_client.send_message("/live/track/set/arm", [track_idx, int(bool(value))])

            try:
                track = self.state["tracks"][track_idx]
                if field in ("volume", "pan", "send_a", "send_b"):
                    track[field] = float(value)
                elif field in ("mute", "solo", "arm"):
                    track[field] = bool(value)
            except (IndexError, KeyError):
                pass

            await self.broadcast({
                "type": "mixer_updated",
                "track": track_idx,
                "field": field,
                "value": value,
            })
            return

        if cmd == "load_device":
            track_idx = int(data["track"])
            name = str(data["name"])
            if not self.mock:
                await ws.send(json.dumps({
                    "type": "notice",
                    "message": f"Stock AbletonOSC cannot insert '{name}' automatically — load it in Ableton and tap Sync.",
                }))
                return
            try:
                track = self.state["tracks"][track_idx]
                dev_index = len(track["devices"])
                track["devices"].append({
                    "index": dev_index,
                    "name": name,
                    "enabled": True,
                    "params": [
                        {"index": 1, "name": "Macro 1", "value": 0.5, "min": 0.0, "max": 1.0, "display": "50%"},
                        {"index": 2, "name": "Macro 2", "value": 0.5, "min": 0.0, "max": 1.0, "display": "50%"},
                        {"index": 3, "name": "Dry/Wet", "value": 0.5, "min": 0.0, "max": 1.0, "display": "50%"},
                        {"index": 4, "name": "Output", "value": 0.75, "min": 0.0, "max": 1.0, "display": "75%"},
                    ],
                })
                await self.broadcast({"type": "state", "data": self.state})
            except (IndexError, KeyError):
                pass
            return

        if cmd == "fire_clip":
            track_idx = int(data["track"])
            slot = int(data["slot"])
            if not self.mock and self.osc_client:
                self.osc_client.send_message("/live/clip/fire", [track_idx, slot])
            try:
                for clip in self.state["tracks"][track_idx].get("clips", []):
                    if clip["state"] == "empty":
                        continue
                    clip["state"] = "playing" if clip["slot"] == slot else "stopped"
                self.state["is_playing"] = True
                await self.broadcast({"type": "state", "data": self.state})
            except (IndexError, KeyError):
                pass
            return

        if cmd == "stop_track_clips":
            track_idx = int(data["track"])
            if not self.mock and self.osc_client:
                self.osc_client.send_message("/live/track/stop_all_clips", [track_idx])
            try:
                for clip in self.state["tracks"][track_idx].get("clips", []):
                    if clip["state"] != "empty":
                        clip["state"] = "stopped"
                await self.broadcast({"type": "state", "data": self.state})
            except (IndexError, KeyError):
                pass
            return

        if cmd == "fire_scene":
            scene_idx = int(data["scene"])
            if not self.mock and self.osc_client:
                self.osc_client.send_message("/live/scene/fire", [scene_idx])
            for track in self.state["tracks"]:
                for clip in track.get("clips", []):
                    if clip["state"] == "empty":
                        continue
                    clip["state"] = "playing" if clip["slot"] == scene_idx else "stopped"
            self.state["is_playing"] = True
            await self.broadcast({"type": "state", "data": self.state})
            return

    def _extract_query_pin(self, ws: WebSocketServerProtocol) -> str:
        from urllib.parse import parse_qs, urlparse
        raw_path = getattr(ws, "path", None)
        if raw_path is None:
            req = getattr(ws, "request", None)
            raw_path = getattr(req, "path", "") if req is not None else ""
        if not raw_path:
            return ""
        qs = parse_qs(urlparse(raw_path).query)
        vals = qs.get("pin")
        return vals[0].strip() if vals else ""

    async def ws_handler(self, ws: WebSocketServerProtocol):
        import hmac
        if self.pin:
            provided = self._extract_query_pin(ws)
            if not provided:
                # Wait briefly for an explicit {"type": "auth", "pin": "..."} message
                try:
                    raw = await asyncio.wait_for(ws.recv(), timeout=5.0)
                    msg = json.loads(raw)
                    if msg.get("type") == "auth":
                        provided = str(msg.get("pin", "")).strip()
                except Exception:
                    pass
            if not provided or not hmac.compare_digest(provided, self.pin):
                await ws.send(json.dumps({"type": "auth_error", "message": "Invalid or missing bridge PIN."}))
                await ws.close(code=4001, reason="Unauthorized")
                log.warning(f"Rejected unauthorized client: {ws.remote_address}")
                return

        self.clients.add(ws)
        log.info(f"Client connected: {ws.remote_address}")
        try:
            await ws.send(json.dumps({"type": "state", "data": self.state}))
            async for raw in ws:
                try:
                    data = json.loads(raw)
                    await self.handle_command(ws, data)
                except Exception as exc:
                    log.warning(f"Bad message: {exc}")
        finally:
            self.clients.discard(ws)
            log.info(f"Client disconnected: {ws.remote_address}")


class DiscoveryProtocol(asyncio.DatagramProtocol):
    def __init__(self, host_name: str, ws_port: int, pin_required: bool = False):
        self.host_name = host_name
        self.ws_port = ws_port
        self.pin_required = pin_required

    def datagram_received(self, data: bytes, addr):
        if data.strip() == DISCOVERY_MAGIC:
            reply = json.dumps({
                "service": "ableton-macro-bridge",
                "name": self.host_name,
                "ws_port": self.ws_port,
                "pin_required": self.pin_required,
            }).encode("utf-8")
            self.transport.sendto(reply, addr)
            log.info(f"Discovery ping answered -> {addr[0]}:{addr[1]}")

    def connection_made(self, transport):
        self.transport = transport


async def main():
    parser = argparse.ArgumentParser(description="Ableton Live WebSocket Bridge")
    parser.add_argument("--mock", action="store_true", help="Run with simulated tracks/macros")
    parser.add_argument("--name", default=socket.gethostname(), help="Display name for auto-discovery")
    parser.add_argument("--port", type=int, default=WS_PORT, help="WebSocket port")
    parser.add_argument("--pin", default="", help="Optional PIN required from mobile clients on shared Wi-Fi")
    args = parser.parse_args()

    bridge = AbletonBridge(mock=args.mock, host_name=args.name, ws_port=args.port, pin=args.pin)
    await bridge.start_osc_listener()

    loop = asyncio.get_running_loop()
    transport, _ = await loop.create_datagram_endpoint(
        lambda: DiscoveryProtocol(args.name, args.port, pin_required=bool(bridge.pin)),
        local_addr=("0.0.0.0", DISCOVERY_PORT),
        allow_broadcast=True,
    )
    log.info(f"UDP auto-discovery listening on 0.0.0.0:{DISCOVERY_PORT}")
    log.info(f"WebSocket bridge listening on ws://0.0.0.0:{args.port} (mock={bridge.mock}, pin={'on' if bridge.pin else 'off'})")

    try:
        async with websockets.serve(bridge.ws_handler, "0.0.0.0", args.port):
            await asyncio.Future()
    finally:
        transport.close()
        if bridge.osc_server_transport:
            bridge.osc_server_transport.close()


if __name__ == "__main__":
    asyncio.run(main())
