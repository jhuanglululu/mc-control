"""What a game folder gets."""

import hashlib
import importlib.util
import json
from pathlib import Path
from zipfile import ZipFile

import pytest

from mccontrol import pack


def offer(tmp_path, monkeypatch, *, data, promised):
    """Make the pack one mod, whose download has this data and whose index promises that."""
    source = tmp_path / "download"
    source.write_bytes(data)
    entry = {
        "path": "mods/some.jar",
        "hashes": {"sha512": hashlib.sha512(promised).hexdigest()},
        "downloads": [source.as_uri()],
    }
    index = tmp_path / "index.json"
    index.write_text(json.dumps({"files": [entry]}))
    monkeypatch.setattr(pack, "INDEX", index)
    monkeypatch.setattr(pack, "STORE", tmp_path / "store")


def test_a_download_with_another_hash_is_refused_and_not_kept(tmp_path, monkeypatch):
    offer(tmp_path, monkeypatch, data=b"changed", promised=b"right")
    with pytest.raises(RuntimeError, match="hash"):
        pack.fetch()
    assert list((tmp_path / "store").iterdir()) == []


def test_a_damaged_file_in_the_store_is_downloaded_again(tmp_path, monkeypatch):
    offer(tmp_path, monkeypatch, data=b"right", promised=b"right")
    (tmp_path / "store").mkdir()
    (tmp_path / "store/some.jar").write_bytes(b"damaged")
    assert [mod.read_bytes() for mod in pack.fetch()] == [b"right"]


def test_a_game_gets_only_the_mods_of_the_pack(tmp_path, monkeypatch):
    offer(tmp_path, monkeypatch, data=b"right", promised=b"right")
    own = tmp_path / "own.jar"
    own.write_bytes(b"own")
    monkeypatch.setattr(pack, "JAR", own)
    mods = tmp_path / "game/mods"
    mods.mkdir(parents=True)
    (mods / "last-version.jar").write_bytes(b"old")
    pack.install(tmp_path / "game")
    assert {mod.name: mod.read_bytes() for mod in mods.iterdir()} == {"some.jar": b"right", "own.jar": b"own"}


def test_options_replace_their_own_lines_and_keep_the_others(tmp_path):
    (tmp_path / "options.txt").write_text(
        "version:1\nmaxFps:120\nkey_key.jump:key.keyboard.j\nresourcePacks:[]\n"
    )
    pack.write_options(tmp_path, {"maxFps": "30"}, 2, 5141)
    lines = (tmp_path / "options.txt").read_text().splitlines()
    assert sorted(lines) == ["key_key.jump:key.keyboard.j", "maxFps:30", "resourcePacks:[]", "version:5141"]


def test_the_jar_is_built_from_the_sources_of_today():
    build = Path(__file__).resolve().parents[2] / "mod/build.py"
    spec = importlib.util.spec_from_file_location("build", build)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    with ZipFile(pack.JAR) as jar:
        assert jar.read("mc-control.sha256").decode() == module.fingerprint(), "Run python3 mod/build.py"
