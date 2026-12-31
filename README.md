# PacketSK

A Skript addon that lets your scripts read, change, cancel, create and send packets. It uses [PacketEvents](https://github.com/retrooper/packetevents).

## Requirements

- Paper 26.1, 26.2 or 26.3
- [Skript](https://github.com/SkriptLang/Skript) 2.15.0 or newer
- PacketEvents 2.12.1 or newer (2.13.0 for Paper 26.2, 2.14.0 for Paper 26.3)

## Installation

Put PacketSK, Skript and PacketEvents into your `plugins` folder and restart the server.

## Documentation

Guides, examples and every packet with its fields: https://nathan-dev07.github.io/packetsk-docs/

## Finding packets

- `/packetsk list title` searches packets and fields
- `/packetsk fields update health` shows what a packet contains

The command needs the permission `packetsk.packets`, which operators have.

## Support

Join the [Discord](https://discord.gg/4RdjF48vZM) for help, bug reports and suggestions.

## Building

Run `gradlew build`. The jar is in `build/libs`.
