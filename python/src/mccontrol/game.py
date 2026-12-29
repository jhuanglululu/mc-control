"""Starting, listing and ending games.

A game runs beside the Modrinth app, not through it: it reads the Minecraft files that the app downloaded, but has a
folder and a home of its own, and never opens the app's accounts or instances. So its players are offline ones.
"""

import fcntl
import json
import os
from pathlib import Path
import platform
import subprocess
import time
from zipfile import ZipFile

from . import link, pack
from .link import GameError

META = Path.home() / "Library/Application Support/ModrinthApp/meta"
JAVA = Path("/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home/bin/java")


def folder(game):
    return pack.DATA / "games" / game


def _version():
    needs = pack.index()["dependencies"]
    return f"{needs['minecraft']}-{needs['fabric-loader']}"


def _spec():
    version = _version()
    file = META / "versions" / version / f"{version}.json"
    if not file.is_file():
        minecraft, loader = version.split("-")
        raise GameError(
            f"The Modrinth app hasn't downloaded Minecraft {minecraft} with Fabric {loader}. Ask the user to "
            "start an instance with these versions there once."
        )
    return json.loads(file.read_text())


def _allowed(library):
    """Whether a library is for this kind of computer, by the rules of Mojang's version file."""
    rules = library.get("rules")
    if not rules:
        return True
    names = {"osx", "osx-arm64"} if platform.machine() == "arm64" else {"osx"}
    result = False
    for rule in rules:
        if "os" not in rule or rule["os"].get("name") in names:
            result = rule["action"] == "allow"
    return result


def libraries():
    """The game's own jar and all that it needs on its class path."""
    jars = []
    for library in _spec()["libraries"]:
        if not library.get("include_in_classpath", True) or not _allowed(library):
            continue
        artifact = library.get("downloads", {}).get("artifact")
        if artifact:
            path = artifact["path"]
        else:
            group, artifact, number = library["name"].split(":")
            path = f"{group.replace('.', '/')}/{artifact}/{number}/{artifact}-{number}.jar"
        jars.append(META / "libraries" / path)
    version = _version()
    jars.append(META / "versions" / version / f"{version}.jar")
    missing = [str(jar) for jar in jars if not jar.is_file()]
    if missing:
        raise GameError(
            f"The Modrinth app's download of Minecraft {version} lacks {', '.join(missing)}. Ask the user to "
            "start an instance with this version there once."
        )
    return jars


def _data_version():
    with ZipFile(libraries()[-1]) as jar:
        return json.loads(jar.read("version.json"))["world_version"]


def _java_command(name, width, height, memory, live):
    run, spec, version = folder(name), _spec(), _version()
    # The game writes downloaded skins beside the assets, so only the assets are shared.
    assets, natives = run / "assets", run / "natives"
    assets.mkdir(exist_ok=True)
    natives.mkdir(exist_ok=True)
    for part in ("indexes", "objects"):
        if not (assets / part).exists():
            (assets / part).symlink_to(META / "assets" / part)
    return [
        JAVA,
        "-XstartOnFirstThread",
        f"-Xmx{memory}M",
        "-XX:+UseZGC",
        # Starting takes much more memory than playing. Without these, Java keeps about 1 GB of it unused.
        "-Xms64M",
        f"-XX:SoftMaxHeapSize={min(memory, 768)}M",
        "-XX:ZUncommitDelay=5",
        "-XX:+UseCompactObjectHeaders",
        "-XX:StackShadowPages=32",
        "--enable-native-access=ALL-UNNAMED",
        "--add-exports",
        "java.base/jdk.internal.misc=ALL-UNNAMED",
        f"-Duser.home={run / 'home'}",
        f"-Djava.library.path={natives}",
        f"-Djna.tmpdir={natives}",
        f"-Dorg.lwjgl.system.SharedLibraryExtractPath={natives}",
        f"-Dio.netty.native.workdir={natives}",
        f"-Dmccontrol.socket={link.socket_path(name)}",
        f"-Dmccontrol.live={'true' if live else 'false'}",
        "-cp",
        ":".join(map(str, libraries())),
        spec["mainClass"],
        # Joining replaces the name.
        "--username", "nobody",
        "--uuid", "0" * 32,
        "--accessToken", "0",
        "--version", version,
        "--versionType", "release",
        "--gameDir", run,
        "--assetsDir", assets,
        "--assetIndex", spec["assetIndex"]["id"],
        "--width", str(width),
        "--height", str(height),
    ]  # fmt: skip


def _ask(game):
    """What the game says about itself, or None if it isn't running."""
    try:
        return link.request("list", game=game, timeout=10)
    except link.NotRunning:
        return None


def start(game="main", *, fine=False, live=False, width=None, height=None, memory=2048, timeout=180):
    """Start a game in the background and wait for its title screen.

    It is light on the computer: 640x360, which a Retina screen draws as 1280x720 pixels, few effects, and no drawing
    but for pictures. `fine` is for pictures of a view: four times the pixels, and what players get. `live` draws all
    the time, for a person who watches. `memory` is MiB of Java heap.
    """
    width, height = width or (1280 if fine else 640), height or (720 if fine else 360)
    link.socket_path(game)
    if not JAVA.is_file():
        raise GameError(f"There is no {JAVA}. Ask the user to install JDK 25.")
    run = folder(game)
    (run / "home").mkdir(parents=True, exist_ok=True)
    with (run / "start.lock").open("w") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise GameError(
                f"Somebody else is starting the game {game}. Wait, or use another --game."
            ) from None
        if _ask(game):
            raise GameError(
                f"The game {game} already runs. Join with it, or start another one with --game NAME."
            )
        pack.install(run)
        pack.write_options(run, pack.FINE if fine else pack.LIGHT, 0 if fine else 2, _data_version())
        with (run / "client.log").open("wb") as log:
            process = subprocess.Popen(
                _java_command(game, width, height, memory, live),
                cwd=run,
                stdin=subprocess.DEVNULL,
                stdout=log,
                stderr=subprocess.STDOUT,
                start_new_session=True,
            )
        try:
            return _wait_for_title(game, process, timeout)
        except BaseException:
            # A game that nobody knows of would keep its memory.
            process.terminate()
            raise


def _wait_for_title(game, process, timeout):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise GameError(
                f"The game ended with {process.returncode} while starting. The reason is in {link.log_path(game)}."
            )
        info = _ask(game)
        if info and not info["loading"]:
            return {"game": game, **info}
        time.sleep(0.2)
    raise GameError(f"No title screen after {timeout} s. The reason may be in {link.log_path(game)}.")


def _resident_mib(pid):
    result = subprocess.run(["ps", "-o", "rss=", "-p", str(pid)], capture_output=True, text=True)
    return int(result.stdout or 0) // 1024


def list():
    """The running games: who is online there, on which port, and how much memory they take."""
    games = []
    for path in sorted(link.SOCKETS.glob("*.sock")):
        try:
            info = _ask(path.stem)
        except GameError as error:
            games.append({"game": path.stem, "error": str(error)})
            continue
        if info:
            games.append({"game": path.stem, **info, "memory": _resident_mib(info["pid"])})
    return games


def quit(game="main", *, timeout=30):
    """End a game, and wait until it is gone."""
    info = link.request("list", game=game)
    link.request("quit", game=game)
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            # It was this process's child if the same program started it.
            os.waitpid(info["pid"], os.WNOHANG)
        except ChildProcessError:
            pass
        try:
            os.kill(info["pid"], 0)
        except ProcessLookupError:
            return {"ok": True}
        time.sleep(0.1)
    raise GameError(f"The game {game} still runs after {timeout} s, as process {info['pid']}.")


def commands(add):
    command = add("start", start, "start a game in the background", account=False, step=False)
    command.add_argument("--fine", action="store_true", help="full looks and size, for pictures of a view")
    command.add_argument("--live", action="store_true", help="draw all the time, for a person who watches")
    command.add_argument("--width", type=int, help="of the window; a Retina screen has twice the pixels")
    command.add_argument("--height", type=int)
    command.add_argument("--memory", type=int, default=2048, help="MiB of Java heap")
    add("list", list, "the running games and who is online", game=False, account=False, step=False)
    add("quit", quit, "end a game", account=False, step=False)
