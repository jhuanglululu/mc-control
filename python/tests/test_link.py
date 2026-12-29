"""Requests, against a socket that answers like a game."""

import json
from pathlib import Path
import socket
import tempfile
import threading

import pytest

from mccontrol import link


@pytest.fixture
def sockets(monkeypatch):
    # pytest's own folders are too long for a socket.
    with tempfile.TemporaryDirectory(dir="/tmp") as folder:
        monkeypatch.setattr(link, "SOCKETS", Path(folder))
        yield Path(folder)


def answer_once(path, reply):
    """Listen at a path, answer one request, and return the list that the request ends up in."""
    listener = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    listener.bind(str(path))
    listener.listen()
    received = []

    def serve():
        with listener, listener.accept()[0] as connection:
            data = b""
            while part := connection.recv(4096):
                data += part
            received.append(json.loads(data))
            connection.sendall(reply)

    thread = threading.Thread(target=serve)
    thread.start()
    return received, thread


def test_request_names_the_account_and_leaves_out_what_is_unset(sockets):
    received, thread = answer_once(sockets / "main.sock", b'{"ok": true}')
    assert link.request("view", account="Alice", timeout=9, hud=False, fov=None) == {"ok": True}
    thread.join()
    assert received == [{"op": "view", "as": "Alice", "timeout": 9, "hud": False}]


def test_errors_of_the_game_are_raised(sockets):
    _, thread = answer_once(sockets / "main.sock", '{"error": "Schließ das Menü."}'.encode())
    with pytest.raises(link.GameError, match="Schließ das Menü"):
        link.request("move")
    thread.join()


def test_a_game_that_dies_before_it_answers_is_an_error(sockets):
    _, thread = answer_once(sockets / "main.sock", b"")
    with pytest.raises(link.GameError, match="client.log"):
        link.request("state")
    thread.join()


def test_a_socket_left_by_a_dead_game_counts_as_not_running(sockets):
    with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as left:
        left.bind(str(sockets / "other.sock"))
    with pytest.raises(link.NotRunning, match="mcc start --game other"):
        link.request("state", game="other")


def test_the_longest_allowed_path_can_be_bound_and_a_longer_one_is_refused(sockets):
    name = "a" * (link.LONGEST_PATH - len(str(sockets / ".sock")))
    with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as listener:
        listener.bind(str(link.socket_path(name)))
    with pytest.raises(link.GameError, match="1 letters too long"):
        link.socket_path(name + "a")


@pytest.mark.parametrize("name", ["", "../main", "a/b", "-x", "a.b"])
def test_a_name_that_could_leave_the_folder_is_refused(name):
    with pytest.raises(link.GameError):
        link.socket_path(name)
