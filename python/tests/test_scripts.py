"""Scripts, which have to be understood and checked as a whole before the game does any of it."""

import pytest

from mccontrol import link, scripts


@pytest.fixture(autouse=True)
def no_game(monkeypatch):
    def connect(*_):
        raise AssertionError("A script was sent to a game while it was read.")

    monkeypatch.setattr(link.socket, "socket", connect)


def test_lines_become_requests_with_quotes_comments_and_negative_numbers():
    steps = scripts.parse(
        "# go there\n"
        "walk-to -3.5 .5 --sprint\n"
        "\n"
        'command "/say it\'s # 1"  # not `a comment`\n'
        "use --at -1 64 0.5 --ticks 3\n"
    )
    assert [step["line"] for step in steps] == [2, 4, 5]
    walk, command, use = (step["request"] for step in steps)
    assert (walk["op"], walk["x"], walk["z"], walk["sprint"]) == ("walk_to", -3.5, 0.5, True)
    assert command == {"op": "command", "command": "/say it's # 1"}
    assert use == {"op": "use", "at": [-1.0, 64.0, 0.5], "ticks": 3}


def test_every_faulty_line_is_named():
    with pytest.raises(link.GameError) as error:
        scripts.parse(
            'look 0 0\nlook 0\ncommand "/x\nleave\nstate --as Bob\nlook 0 0 --game other\nrun x\nlook 0 nan\nlook 9 9'
        )
    lines = [line.split(",")[0] for line in str(error.value).splitlines() if line.startswith("line ")]
    assert lines == [f"line {number}" for number in range(2, 9)]


def test_reading_a_script_leaves_later_requests_alone(monkeypatch):
    with pytest.raises(link.GameError):
        scripts.parse("look 0")
    with pytest.raises(AssertionError, match="was sent"):
        link.request("state")
