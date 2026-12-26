# Cowbleton Live 69 — WebSocket Bridge + UDP Discovery + QR Pairing
# Connects to AbletonOSC (UDP 11000/11001) or runs in --mock mode for testing.
import argparse
import asyncio
import hmac
import json
import logging
import os
import socket
import sys
import threading
from pathlib import Path
from typing import Any, Dict, List, Set
from urllib.parse import parse_qs, urlparse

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


def get_local_ip() -> str:
    """Best-effort LAN IPv4 address for QR pairing."""
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.connect(("8.8.8.8", 80))
        return sock.getsockname()[0]
    except OSError:
        try:
            return socket.gethostbyname(socket.gethostname())
        except OSError:
            return "127.0.0.1"
    finally:
        sock.close()


def print_qr_pairing(ip: str, port: int, pin: str = "") -> str:
    uri = f"cowbleton://{ip}:{port}"
    if pin:
        uri += f"?pin={pin}"
    print("\n=== Cowbleton Live 69 Pairing ===")
    print(f"URI: {uri}")
    try:
        import qrcode
        qr = qrcode.QRCode(border=1)
        qr.add_data(uri)
        qr.make(fit=True)
        qr.print_ascii(invert=True)
    except Exception as exc:
        log.debug(f"QR code unavailable: {exc}")
    print("=================================\n")
    return uri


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
        "metronome": False,
        "loop_enabled": False,
        "session_record": False,
        "tempo": 124.0,
        "master_volume": 0.85,
        "cue_volume": 0.80,
        "selected_track": 0,
        "selected_device": 0,
        "live_version": "Mock 12.1",
        "osc_connected": True,
        "supports_device_load": True,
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
        "return_tracks": [
            {
                "index": 0,
                "name": "A Reverb",
                "color": "#9B6BFF",
                "volume": 0.72,
                "pan": 0.0,
                "mute": False,
                "solo": False,
            },
            {
                "index": 1,
                "name": "B Delay",
                "color": "#22D3EE",
                "volume": 0.65,
                "pan": 0.0,
                "mute": False,
                "solo": False,
            },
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
                    {"slot": 0, "name": "Pad Intro", "state": "stopped", "color": "#9B6BFF"},
                    {"slot": 1, "name": "Arp A", "state": "playing", "color": "#D946EF"},
                    {"slot": 2, "name": "Lead Hook", "state": "stopped", "color": "#E879F9"},
                    {"slot": 3, "name": "Fade Out", "state": "stopped", "color": "#7C3AED"},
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
                    {"slot": 0, "name": "", "state": "empty", "color": ""},
                    {"slot": 1, "name": "Sub Pulse", "state": "playing", "color": "#22D3EE"},
                    {"slot": 2, "name": "Drop Bass", "state": "stopped", "color": "#06B6D4"},
                    {"slot": 3, "name": "", "state": "empty", "color": ""},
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
                    {"slot": 0, "name": "Hats", "state": "stopped", "color": "#10E8A8"},
                    {"slot": 1, "name": "Groove A", "state": "playing", "color": "#059669"},
                    {"slot": 2, "name": "Full Kit", "state": "stopped", "color": "#34D399"},
                    {"slot": 3, "name": "Break", "state": "stopped", "color": "#0D9488"},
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
        "metronome": False,
        "loop_enabled": False,
        "session_record": False,
        "tempo": 120.0,
        "master_volume": 0.85,
        "cue_volume": 0.85,
        "selected_track": 0,
        "selected_device": 0,
        "live_version": "",
        "osc_connected": False,
        "supports_device_load": False,
        "scenes": [],
        "return_tracks": [],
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
        self._value_string_tasks: Dict[str, asyncio.Task] = {}
        self._listened_tracks: Set[int] = set()
        self._song_listeners_started = False
        self._warned_master_osc = False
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

    async def scan_plugins_async(self):
        loop = asyncio.get_running_loop()
        installed = await loop.run_in_executor(None, scan_installed_plugins)
        if not installed:
            return
        existing_names = {d["name"].lower() for d in self.state["available_devices"]}
        added = 0
        for plugin in installed:
            if plugin["name"].lower() not in existing_names:
                self.state["available_devices"].append(plugin)
                existing_names.add(plugin["name"].lower())
                added += 1
        if added:
            log.info(f"Detected {added} installed plugins")
            self.schedule_state_broadcast()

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

    def _schedule_value_string_query(self, track_idx: int, device_idx: int, param_idx: int):
        if self.mock or not self.osc_client:
            return
        key = f"{track_idx}:{device_idx}:{param_idx}"
        prev = self._value_string_tasks.get(key)
        if prev and not prev.done():
            prev.cancel()

        async def _query():
            await asyncio.sleep(0.08)
            if self.osc_client:
                self.osc_client.send_message(
                    "/live/device/get/parameter/value_string",
                    [track_idx, device_idx, param_idx],
                )

        self._value_string_tasks[key] = asyncio.create_task(_query())

    async def start_osc_listener(self):
        if self.mock or not self.osc_client:
            log.info("AbletonOSC: Mock mode active")
            return
        from pythonosc.dispatcher import Dispatcher
        from pythonosc.osc_server import AsyncIOOSCUDPServer

        dispatcher = Dispatcher()
        dispatcher.map("/live/application/get/version", self._on_osc_live_version)
        dispatcher.map("/live/test", self._on_osc_test)
        dispatcher.map("/live/song/get/tempo", self._on_osc_tempo)
        dispatcher.map("/live/song/get/is_playing", self._on_osc_is_playing)
        dispatcher.map("/live/song/get/metronome", self._on_osc_metronome)
        dispatcher.map("/live/song/get/loop", self._on_osc_loop)
        dispatcher.map("/live/song/get/session_record", self._on_osc_session_record)
        dispatcher.map("/live/song/get/num_tracks", self._on_osc_num_tracks)
        dispatcher.map("/live/song/get/num_scenes", self._on_osc_num_scenes)
        dispatcher.map("/live/song/get/return_tracks", self._on_osc_return_tracks)
        dispatcher.map("/live/scene/get/name", self._on_osc_scene_name)
        dispatcher.map("/live/view/get/selected_track", self._on_osc_selected_track)
        dispatcher.map("/live/view/get/selected_device", self._on_osc_selected_device)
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
        dispatcher.map("/live/clip/get/color", self._on_osc_clip_color)
        dispatcher.map("/live/track/get/devices/name", self._on_osc_device_names)
        dispatcher.map("/live/device/get/parameters/name", self._on_osc_param_names)
        dispatcher.map("/live/device/get/parameters/value", self._on_osc_param_values)
        dispatcher.map("/live/device/get/parameter/value", self._on_osc_param_value)
        dispatcher.map("/live/device/get/parameter/value_string", self._on_osc_param_value_string)

        loop = asyncio.get_running_loop()
        server = AsyncIOOSCUDPServer((ABLETON_OSC_HOST, ABLETON_OSC_RECV_PORT), dispatcher, loop)
        self.osc_server_transport, _ = await server.create_serve_endpoint()
        log.info(f"OSC listener ready on {ABLETON_OSC_HOST}:{ABLETON_OSC_RECV_PORT}")
        self.request_full_sync()

        async def _diagnose():
            await asyncio.sleep(1.5)
            if self.state.get("osc_connected"):
                ver = self.state.get("live_version") or "Unknown version"
                log.info(f"AbletonOSC: Connected (Live {ver})")
            else:
                log.warning(
                    "AbletonOSC: Not responding on UDP 11000. "
                    "Make sure Ableton Live is open with AbletonOSC enabled in Preferences > Link/Tempo/MIDI."
                )

        asyncio.create_task(_diagnose())

    def request_full_sync(self):
        if self.mock or not self.osc_client:
            return
        if not self._song_listeners_started:
            for addr in (
                "/live/song/start_listen/tempo",
                "/live/song/start_listen/is_playing",
                "/live/song/start_listen/metronome",
                "/live/song/start_listen/loop",
                "/live/song/start_listen/session_record",
                "/live/view/start_listen/selected_track",
                "/live/view/start_listen/selected_device",
            ):
                self.osc_client.send_message(addr, [])
            self._song_listeners_started = True
        self.osc_client.send_message("/live/application/get/version", [])
        self.osc_client.send_message("/live/test", [])
        self.osc_client.send_message("/live/song/get/tempo", [])
        self.osc_client.send_message("/live/song/get/is_playing", [])
        self.osc_client.send_message("/live/song/get/metronome", [])
        self.osc_client.send_message("/live/song/get/loop", [])
        self.osc_client.send_message("/live/song/get/session_record", [])
        self.osc_client.send_message("/live/song/get/num_tracks", [])
        self.osc_client.send_message("/live/song/get/num_scenes", [])
        self.osc_client.send_message("/live/song/get/return_tracks", [])
        self.osc_client.send_message("/live/view/get/selected_track", [])
        self.osc_client.send_message("/live/view/get/selected_device", [])
        log.info("Requested full sync from AbletonOSC")

    def _mark_osc_alive(self):
        if not self.state.get("osc_connected"):
            self.state["osc_connected"] = True
            self.schedule_state_broadcast()

    def _on_osc_live_version(self, address, *args):
        self._mark_osc_alive()
        if len(args) >= 2:
            self.state["live_version"] = f"{args[0]}.{args[1]}"
        elif args:
            self.state["live_version"] = str(args[0])
        self.schedule_state_broadcast()

    def _on_osc_test(self, address, *args):
        self._mark_osc_alive()

    def _on_osc_metronome(self, address, *args):
        self._mark_osc_alive()
        if args:
            self.state["metronome"] = bool(args[0])
            asyncio.create_task(self.broadcast({"type": "transport_flags", "metronome": self.state["metronome"]}))

    def _on_osc_loop(self, address, *args):
        self._mark_osc_alive()
        if args:
            self.state["loop_enabled"] = bool(args[0])
            asyncio.create_task(self.broadcast({"type": "transport_flags", "loop_enabled": self.state["loop_enabled"]}))

    def _on_osc_session_record(self, address, *args):
        self._mark_osc_alive()
        if args:
            self.state["session_record"] = bool(args[0])
            asyncio.create_task(self.broadcast({"type": "transport_flags", "session_record": self.state["session_record"]}))

    def _on_osc_selected_track(self, address, *args):
        self._mark_osc_alive()
        if args:
            track_idx = int(args[0])
            self.state["selected_track"] = track_idx
            asyncio.create_task(self.broadcast({"type": "selection_updated", "track": track_idx}))

    def _on_osc_selected_device(self, address, *args):
        self._mark_osc_alive()
        if len(args) >= 2:
            track_idx, dev_idx = int(args[0]), int(args[1])
            self.state["selected_track"] = track_idx
            self.state["selected_device"] = dev_idx
            asyncio.create_task(self.broadcast({"type": "selection_updated", "track": track_idx, "device": dev_idx}))
        elif args:
            dev_idx = int(args[0])
            self.state["selected_device"] = dev_idx
            asyncio.create_task(self.broadcast({"type": "selection_updated", "device": dev_idx}))

    def _on_osc_return_tracks(self, address, *args):
        """Optional patch handler returning return track names."""
        self._mark_osc_alive()
        names = [str(n) for n in args]
        self.state["return_tracks"] = [
            {
                "index": i,
                "name": name,
                "color": "#9B6BFF" if i == 0 else "#22D3EE",
                "volume": 0.75,
                "pan": 0.0,
                "mute": False,
                "solo": False,
            }
            for i, name in enumerate(names)
        ]
        self.schedule_state_broadcast()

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
        self._mark_osc_alive()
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
        self._mark_osc_alive()
        if not args:
            return
        num_tracks = max(0, int(args[0]))
        if len(self.state["tracks"]) > num_tracks:
            self.state["tracks"] = self.state["tracks"][:num_tracks]
        stale = {i for i in self._listened_tracks if i >= num_tracks}
        for i in stale:
            self.osc_client.send_message("/live/track/stop_listen/playing_slot_index", [i])
            self.osc_client.send_message("/live/track/stop_listen/fired_slot_index", [i])
        self._listened_tracks -= stale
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
            if i not in self._listened_tracks:
                self.osc_client.send_message("/live/track/start_listen/playing_slot_index", [i])
                self.osc_client.send_message("/live/track/start_listen/fired_slot_index", [i])
                self._listened_tracks.add(i)
        self.schedule_state_broadcast()

    def _on_osc_track_name(self, address, *args):
        if len(args) < 2:
            return
        self._ensure_track(int(args[0]))["name"] = str(args[1])
        self.schedule_state_broadcast()

    def _on_osc_track_has_midi(self, address, *args):
        if len(args) < 2:
            return
        self._ensure_track(int(args[0]))["type"] = "midi" if bool(args[1]) else "audio"
        self.schedule_state_broadcast()

    def _on_osc_track_send(self, address, *args):
        if len(args) < 3:
            return
        track_idx, send_idx, val = int(args[0]), int(args[1]), float(args[2])
        field = "send_a" if send_idx == 0 else "send_b" if send_idx == 1 else None
        if field is None:
            return
        self._ensure_track(track_idx)[field] = max(0.0, min(1.0, val))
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
        try:
            rgb = int(args[1]) & 0xFFFFFF
            self._ensure_track(int(args[0]))["color"] = f"#{rgb:06X}"
        except (TypeError, ValueError):
            return
        self.schedule_state_broadcast()

    def _on_osc_clips_name(self, address, *args):
        if len(args) < 1:
            return
        track_idx = int(args[0])
        max_slots = len(self.state["scenes"]) if self.state.get("scenes") else 16
        max_slots = min(max_slots, 16)
        names = args[1:1 + max_slots]
        track = self._ensure_track(track_idx)
        existing_states = {c["slot"]: c.get("state", "stopped") for c in track.get("clips", [])}
        existing_names = {c["slot"]: c.get("name", "") for c in track.get("clips", [])}
        existing_colors = {c["slot"]: c.get("color", "") for c in track.get("clips", [])}
        clips = []
        for slot, raw_name in enumerate(names):
            name = str(raw_name).strip() if raw_name is not None else ""
            if name:
                state = existing_states.get(slot, "stopped")
                if state == "empty":
                    state = "stopped"
                clips.append({"slot": slot, "name": name, "state": state, "color": existing_colors.get(slot, "")})
                if self.osc_client:
                    self.osc_client.send_message("/live/clip/get/color", [track_idx, slot])
            else:
                prev_state = existing_states.get(slot, "empty")
                prev_name = existing_names.get(slot, "") if prev_state != "empty" else ""
                clips.append({"slot": slot, "name": prev_name, "state": prev_state, "color": existing_colors.get(slot, "")})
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
            target = {"slot": slot_idx, "name": "", "state": "empty", "color": ""}
            clips.append(target)
        if has_clip:
            if not target["name"]:
                target["name"] = f"Clip {slot_idx + 1}"
            if target["state"] == "empty":
                target["state"] = "stopped"
            if self.osc_client:
                self.osc_client.send_message("/live/clip/get/color", [track_idx, slot_idx])
        else:
            target["name"] = ""
            target["state"] = "empty"
            target["color"] = ""
        self.schedule_state_broadcast()

    def _on_osc_clip_color(self, address, *args):
        if len(args) < 3:
            return
        track_idx, slot_idx = int(args[0]), int(args[1])
        try:
            rgb = int(args[2]) & 0xFFFFFF
            hex_color = f"#{rgb:06X}"
        except (TypeError, ValueError):
            return
        track = self._ensure_track(track_idx)
        for clip in track.get("clips", []):
            if clip["slot"] == slot_idx:
                clip["color"] = hex_color
                break
        self.schedule_state_broadcast()

    def _on_osc_track_volume(self, address, *args):
        if len(args) < 2:
            return
        track_idx, val = int(args[0]), max(0.0, min(1.0, float(args[1])))
        self._ensure_track(track_idx)["volume"] = val
        asyncio.create_task(self.broadcast({"type": "mixer_updated", "track": track_idx, "field": "volume", "value": val}))

    def _on_osc_track_pan(self, address, *args):
        if len(args) < 2:
            return
        track_idx, val = int(args[0]), max(-1.0, min(1.0, float(args[1])))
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
        if len(args) < 4:
            return
        track_idx, device_idx, param_idx, value = int(args[0]), int(args[1]), int(args[2]), float(args[3])
        display = f"{int(round(value * 100))}%"
        try:
            params = self.state["tracks"][track_idx]["devices"][device_idx]["params"]
            for p in params:
                if p["index"] == param_idx:
                    p["value"] = value
                    # Keep existing rich unit string until value_string reply updates it
                    if not p.get("display") or p["display"].endswith("%"):
                        p["display"] = display
                    else:
                        display = p["display"]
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

    def _on_osc_param_value_string(self, address, *args):
        if len(args) < 4:
            return
        track_idx, device_idx, param_idx = int(args[0]), int(args[1]), int(args[2])
        display = str(args[3]).strip()
        if not display:
            return
        value = None
        try:
            params = self.state["tracks"][track_idx]["devices"][device_idx]["params"]
            for p in params:
                if p["index"] == param_idx:
                    p["display"] = display
                    value = p["value"]
                    break
        except (IndexError, KeyError):
            return
        if value is not None:
            asyncio.create_task(self.broadcast({
                "type": "param_updated",
                "track": track_idx,
                "device": device_idx,
                "param": param_idx,
                "value": value,
                "display": display,
            }))

    def _on_osc_tempo(self, address, *args):
        self._mark_osc_alive()
        if args:
            self.state["tempo"] = float(args[0])
            asyncio.create_task(self.broadcast({"type": "tempo", "tempo": self.state["tempo"]}))

    def _on_osc_is_playing(self, address, *args):
        self._mark_osc_alive()
        if args:
            self.state["is_playing"] = bool(args[0])
            asyncio.create_task(self.broadcast({"type": "transport", "is_playing": self.state["is_playing"]}))

    def _on_osc_device_names(self, address, *args):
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
        if len(args) < 3:
            return
        track_idx, device_idx = int(args[0]), int(args[1])
        names = [str(n) for n in args[2:]]
        try:
            dev = self.state["tracks"][track_idx]["devices"][device_idx]
            dev["params"] = [
                {"index": i, "name": name, "value": 0.0, "min": 0.0, "max": 1.0, "display": "0%"}
                for i, name in enumerate(names) if i > 0
            ][:16]
            if self.osc_client:
                for p in dev["params"]:
                    self.osc_client.send_message(
                        "/live/device/get/parameter/value_string",
                        [track_idx, device_idx, p["index"]],
                    )
            self.schedule_state_broadcast()
        except (IndexError, KeyError):
            pass

    def _on_osc_param_values(self, address, *args):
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
                    if not p.get("display") or p["display"].endswith("%"):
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
                self._schedule_value_string_query(track_idx, device_idx, param_idx)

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

            await self.broadcast({
                "type": "param_updated",
                "track": track_idx,
                "device": device_idx,
                "param": param_idx,
                "value": value,
                "display": display,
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
                await self.broadcast({"type": "transport", "is_playing": True})
            elif action == "stop":
                self.state["is_playing"] = False
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/stop_playing", [])
                await self.broadcast({"type": "transport", "is_playing": False})
            elif action == "metronome":
                val = not self.state.get("metronome", False)
                self.state["metronome"] = val
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/set/metronome", [int(val)])
                await self.broadcast({"type": "transport_flags", "metronome": val})
            elif action == "loop":
                val = not self.state.get("loop_enabled", False)
                self.state["loop_enabled"] = val
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/set/loop", [int(val)])
                await self.broadcast({"type": "transport_flags", "loop_enabled": val})
            elif action == "record":
                val = not self.state.get("session_record", False)
                self.state["session_record"] = val
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/set/session_record", [int(val)])
                await self.broadcast({"type": "transport_flags", "session_record": val})
            elif action == "undo":
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/undo", [])
            elif action == "redo":
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/redo", [])
            elif action == "capture_midi":
                if not self.mock and self.osc_client:
                    self.osc_client.send_message("/live/song/capture_midi", [])
                    async def _resync():
                        await asyncio.sleep(0.25)
                        self.request_full_sync()
                    asyncio.create_task(_resync())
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
            if not self.mock and not self._warned_master_osc:
                self._warned_master_osc = True
                log.info("Note: stock AbletonOSC does not expose master/cue volume without a Remote Script patch.")
            await self.broadcast({"type": "master_updated", "field": field, "value": value})
            return

        if cmd == "set_return":
            ret_idx = int(data["index"])
            field = str(data["field"])
            value = data["value"]
            if field == "volume":
                value = max(0.0, min(1.0, float(value)))
            elif field == "pan":
                value = max(-1.0, min(1.0, float(value)))
            elif field in ("mute", "solo"):
                value = bool(value)
            try:
                rt = self.state["return_tracks"][ret_idx]
                if field in ("volume", "pan", "mute", "solo"):
                    rt[field] = value
            except (IndexError, KeyError):
                pass
            if not self.mock and self.osc_client:
                log.debug(f"Return track {ret_idx}.{field}={value} (stock AbletonOSC has no separate return track API)")
            await self.broadcast({"type": "return_updated", "index": ret_idx, "field": field, "value": value})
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

                async def _delayed_sync():
                    await asyncio.sleep(0.25)
                    self.request_full_sync()

                asyncio.create_task(_delayed_sync())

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

            if field in ("volume", "send_a", "send_b"):
                value = max(0.0, min(1.0, float(value)))
            elif field == "pan":
                value = max(-1.0, min(1.0, float(value)))
            elif field in ("mute", "solo", "arm"):
                value = bool(value)

            if not self.mock and self.osc_client:
                if field == "volume":
                    self.osc_client.send_message("/live/track/set/volume", [track_idx, value])
                elif field == "pan":
                    self.osc_client.send_message("/live/track/set/panning", [track_idx, value])
                elif field == "send_a":
                    self.osc_client.send_message("/live/track/set/send", [track_idx, 0, value])
                elif field == "send_b":
                    self.osc_client.send_message("/live/track/set/send", [track_idx, 1, value])
                elif field == "mute":
                    self.osc_client.send_message("/live/track/set/mute", [track_idx, int(value)])
                elif field == "solo":
                    self.osc_client.send_message("/live/track/set/solo", [track_idx, int(value)])
                elif field == "arm":
                    self.osc_client.send_message("/live/track/set/arm", [track_idx, int(value)])

            try:
                track = self.state["tracks"][track_idx]
                if field in ("volume", "pan", "send_a", "send_b", "mute", "solo", "arm"):
                    track[field] = value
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

        if cmd == "stop_all_clips":
            if not self.mock and self.osc_client:
                self.osc_client.send_message("/live/song/stop_all_clips", [])
            for track in self.state["tracks"]:
                for clip in track.get("clips", []):
                    if clip["state"] != "empty":
                        clip["state"] = "stopped"
            await self.broadcast({"type": "state", "data": self.state})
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
        if self.pin:
            provided = self._extract_query_pin(ws)
            if not provided:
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


def start_tray_icon(bridge: AbletonBridge, loop: asyncio.AbstractEventLoop, stop_event: asyncio.Event):
    """Best-effort Windows system tray icon (runs in daemon thread)."""
    if sys.platform != "win32":
        return
    try:
        import pystray
        from PIL import Image, ImageDraw
    except Exception:
        return

    try:
        img = Image.new("RGBA", (64, 64), (15, 20, 24, 255))
        draw = ImageDraw.Draw(img)
        draw.ellipse((8, 8, 56, 56), fill=(217, 70, 239, 255))
        draw.ellipse((20, 20, 44, 44), fill=(15, 20, 24, 255))

        def _quit(icon, item):
            icon.stop()
            loop.call_soon_threadsafe(stop_event.set)

        def _resync(icon, item):
            loop.call_soon_threadsafe(bridge.request_full_sync)

        menu = pystray.Menu(
            pystray.MenuItem(f"Cowbleton Bridge (:{bridge.ws_port})", None, enabled=False),
            pystray.MenuItem("Resync Ableton", _resync),
            pystray.MenuItem("Quit", _quit),
        )
        icon = pystray.Icon("CowbletonBridge", img, "Cowbleton Live 69 Bridge", menu)
        threading.Thread(target=icon.run, daemon=True).start()
        log.info("System tray icon active")
    except Exception as exc:
        log.debug(f"Tray icon skipped: {exc}")


async def main():
    parser = argparse.ArgumentParser(description="Ableton Live WebSocket Bridge")
    parser.add_argument("--mock", action="store_true", help="Run with simulated tracks/macros")
    parser.add_argument("--name", default=socket.gethostname(), help="Display name for auto-discovery")
    parser.add_argument("--port", type=int, default=WS_PORT, help="WebSocket port")
    parser.add_argument("--pin", default="", help="Optional PIN required from mobile clients on shared Wi-Fi")
    parser.add_argument("--no-tray", action="store_true", help="Disable Windows system tray icon")
    args = parser.parse_args()

    bridge = AbletonBridge(mock=args.mock, host_name=args.name, ws_port=args.port, pin=args.pin)
    await bridge.start_osc_listener()

    loop = asyncio.get_running_loop()
    transport, _ = await loop.create_datagram_endpoint(
        lambda: DiscoveryProtocol(args.name, args.port, pin_required=bool(bridge.pin)),
        local_addr=("0.0.0.0", DISCOVERY_PORT),
        allow_broadcast=True,
    )
    local_ip = get_local_ip()
    print_qr_pairing(local_ip, args.port, bridge.pin)
    log.info(f"UDP auto-discovery listening on 0.0.0.0:{DISCOVERY_PORT}")
    log.info(f"WebSocket bridge listening on ws://{local_ip}:{args.port} (mock={bridge.mock}, pin={'on' if bridge.pin else 'off'})")

    stop_event = asyncio.Event()
    if not args.no_tray:
        start_tray_icon(bridge, loop, stop_event)

    try:
        async with websockets.serve(bridge.ws_handler, "0.0.0.0", args.port):
            asyncio.create_task(bridge.scan_plugins_async())
            await stop_event.wait()
    finally:
        transport.close()
        if bridge.osc_server_transport:
            bridge.osc_server_transport.close()


if __name__ == "__main__":
    asyncio.run(main())
