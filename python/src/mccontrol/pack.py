"""The mods and settings of the games: which files, where they are kept, and what the game's options say."""

import hashlib
import json
import os
from pathlib import Path
import urllib.request

FILES = Path(__file__).resolve().parent / "files"
INDEX = FILES / "modrinth.index.json"
JAR = FILES / "mc-control.jar"
DATA = Path.home() / "Library/Application Support/mc-control"
STORE = DATA / "mods"

# What a new game folder starts with. The game may change these.
FIRST = {
    "lang": "zh_tw",
    "tutorialStep": "none",
    "skipMultiplayerWarning": "true",
    "joinedFirstServer": "true",
    "onboardAccessibility": "false",
    "telemetryOptInExtra": "false",
    "hideSplashTexts": "true",
}
# Set again at each start, whatever the game wrote into its file.
ALWAYS = {
    # Any other preset, such as the one of a new folder, sets the options below again when the game starts.
    "graphicsPreset": '"custom"',
    "soundCategory_master": "0.0",
    "pauseOnLostFocus": "false",
    "inactivityFpsLimit": '"minimized"',
    "enableVsync": "false",
    "bobView": "false",
    "fovEffectScale": "0.0",
    "simulationDistance": "5",
    # A chunk that is still fading in would be half transparent in a picture.
    "chunkSectionFadeInTime": "0.0",
}
LIGHT = ALWAYS | {
    # With the game's own choice (Vulkan) macOS slows a window that another one covers to 1 to 4 frames a second.
    "preferredGraphicsBackend": '"opengl"',
    "renderDistance": "12",
    "maxFps": "30",
    "guiScale": "2",
    "renderClouds": '"false"',
    "entityShadows": "false",
    "biomeBlendRadius": "0",
    "cutoutLeaves": "false",
    "weatherRadius": "5",
}
FINE = ALWAYS | {
    # What players get, with its own faults.
    "preferredGraphicsBackend": '"default"',
    "renderDistance": "32",
    "maxFps": "60",
    "guiScale": "3",
    "renderClouds": '"true"',
    "entityShadows": "true",
    "biomeBlendRadius": "2",
    "cutoutLeaves": "true",
    "weatherRadius": "10",
}


def index():
    return json.loads(INDEX.read_text())


def _matches(file, expected):
    return file.is_file() and hashlib.sha512(file.read_bytes()).hexdigest() == expected


def fetch():
    """Return the pack's mods, each checked by its hash. What is missing is downloaded once for all games."""
    STORE.mkdir(parents=True, exist_ok=True)
    mods = []
    for entry in index()["files"]:
        file, expected = STORE / Path(entry["path"]).name, entry["hashes"]["sha512"]
        if not _matches(file, expected):
            with urllib.request.urlopen(entry["downloads"][0], timeout=60) as reply:
                data = reply.read()
            if hashlib.sha512(data).hexdigest() != expected:
                raise RuntimeError(
                    f"The download of {file.name} doesn't have the hash of {INDEX}. Try again. If it stays "
                    "so, the file changed at its source and must not be used."
                )
            # Another start may read the file at the same time.
            part = file.with_suffix(f".{os.getpid()}")
            part.write_bytes(data)
            part.replace(file)
        mods.append(file)
    return mods


def install(folder):
    """Put exactly the pack's mods and mc-control's own into a game folder."""
    if not JAR.is_file():
        raise RuntimeError(
            f"This installation has no {JAR.name}. Run `python3 mod/build.py` in the mc-control repository, "
            "then `uv tool install --force ./python`."
        )
    mods = folder / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    wanted = [*fetch(), JAR]
    for old in mods.glob("*.jar"):
        if old.name not in {mod.name for mod in wanted}:
            old.unlink()
    for mod in wanted:
        target, data = mods / mod.name, mod.read_bytes()
        if not target.is_file() or target.read_bytes() != data:
            target.write_bytes(data)


def write_options(folder, looks, builders, version):
    """Set these options in a game folder, and how many threads build chunks (0: Sodium decides).

    `version` is the number that the game gives its saved data. It converts options without one from the oldest
    version, and then forgets which graphics to use.
    """
    looks = {"version": str(version)} | looks
    path = folder / "options.txt"
    if path.is_file():
        lines = path.read_text().splitlines()
    else:
        lines = [f"{key}:{value}" for key, value in FIRST.items()]
    lines = [line for line in lines if line.split(":")[0] not in looks]
    path.write_text("\n".join(lines + [f"{key}:{value}" for key, value in looks.items()]) + "\n")

    # Sodium adds what the file lacks.
    path = folder / "config/sodium-options.json"
    path.parent.mkdir(exist_ok=True)
    sodium = json.loads(path.read_text()) if path.is_file() else {}
    sodium.setdefault("performance", {})["chunk_builder_threads"] = builders
    path.write_text(json.dumps(sodium, indent=2))
