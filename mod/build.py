"""Build the mod into the Python package, against the Minecraft that Modrinth downloaded and the pack's own mods."""

import hashlib
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent / "python/src"))
from mccontrol import game, pack  # noqa: E402

JDK = Path(os.environ["JDK25"]) if "JDK25" in os.environ else game.JAVA.parents[1]
# The jars inside Fabric API and Fabric's loader that the sources use.
PARTS = (
    "fabric-api-base-",
    "fabric-lifecycle-events-v1-",
    "fabric-networking-api-v1-",
    "mixinextras-fabric-",
)


def sources():
    return sorted([*ROOT.glob("src/**/*.java"), *ROOT.glob("*.json")])


def fingerprint():
    """A hash of the sources, which the jar carries so that a test can tell when it is out of date."""
    digest = hashlib.sha256()
    for file in sources():
        digest.update(f"{file.relative_to(ROOT)}\n".encode() + file.read_bytes())
    return digest.hexdigest()


def classpath(tmp):
    for jar in [*game.libraries(), *pack.fetch()]:
        yield jar
        if jar.name.startswith(("fabric-api-", "fabric-loader-")):
            with ZipFile(jar) as archive:
                for entry in archive.namelist():
                    if entry.startswith(tuple("META-INF/jars/" + part for part in PARTS)):
                        target = tmp / Path(entry).name
                        target.write_bytes(archive.read(entry))
                        yield target


def main():
    with tempfile.TemporaryDirectory() as folder:
        tmp = Path(folder)
        classes = tmp / "classes"
        compiled = subprocess.run(
            [
                JDK / "bin/javac",
                *("--release", "25", "-proc:none", "-Xlint:all,-classfile,-processing,-path,-serial"),
                *("-cp", os.pathsep.join(map(str, classpath(tmp)))),
                *("-d", classes),
                *ROOT.glob("src/**/*.java"),
            ]
        )
        if compiled.returncode:
            sys.exit(compiled.returncode)
        (classes / "mc-control.sha256").write_text(fingerprint())
        configs = [part for file in ROOT.glob("*.json") for part in ("-C", ROOT, file.name)]
        subprocess.run(
            [JDK / "bin/jar", "--create", "--file", pack.JAR, *configs, "-C", classes, "."], check=True
        )
    print(pack.JAR)


if __name__ == "__main__":
    main()
