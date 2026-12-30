"""Play and look through a Minecraft client of its own. The functions have the names of the `mcc` commands."""

from .accounts import join, leave, state, wait_for
from .acting import attack, look_at, use, walk_to
from .films import around, film, sheet
from .game import list, quit, start
from .link import GameError
from .moving import command, look, move, slot, stop
from .pictures import record, screenshot, view, wait_drawn
from .screens import click, escape
from .scripts import run
from .sensing import block, chat, click_slot, entities, inventory, target
from .waiting import wait

__all__ = [
    "GameError",
    "around",
    "attack",
    "block",
    "chat",
    "click",
    "click_slot",
    "command",
    "entities",
    "escape",
    "film",
    "inventory",
    "join",
    "leave",
    "list",
    "look",
    "look_at",
    "move",
    "quit",
    "record",
    "run",
    "screenshot",
    "sheet",
    "slot",
    "start",
    "state",
    "stop",
    "target",
    "use",
    "view",
    "wait",
    "wait_drawn",
    "wait_for",
    "walk_to",
]
