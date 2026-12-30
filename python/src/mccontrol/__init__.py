"""Play and look through a Minecraft client of its own. The functions have the names of the `mcc` commands."""

from .accounts import join, lag, leave, state, wait_for
from .acting import attack, look_at, use, walk_to
from .films import around, film, sheet
from .game import list, quit, start
from .link import GameError
from .moving import command, look, move, slot, stop
from .pictures import record, screenshot, view, wait_drawn
from .screens import click, escape
from .scripts import run
from .sensing import chat, click_slot, entities, inventory, particles, sounds, target
from .waiting import wait

__all__ = [
    "GameError",
    "around",
    "attack",
    "chat",
    "click",
    "click_slot",
    "command",
    "entities",
    "escape",
    "film",
    "inventory",
    "join",
    "lag",
    "leave",
    "list",
    "look",
    "look_at",
    "move",
    "particles",
    "quit",
    "record",
    "run",
    "screenshot",
    "sheet",
    "slot",
    "sounds",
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
