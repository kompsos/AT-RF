# Remodel: what is done and what is left

Based on 0.17.1. Everything is drawn by `tools/make_assets.py`; nothing in the resources folder is edited by hand.

## The rules it follows

- Every part starts from what the real one has: a card has a bracket with its real sockets, contacts, one big chip and few small ones; a radio has a dial, knobs and a speaker where a hand would look for them.
- One size of pixel for each model: 4 to a sixteenth of a block for blocks, 8 for things held in the hand.
- Few colors for each material. Shadows are a little colder, lights a little warmer. Tops are brightest.
- No noise, no blurred edges, no shading that follows the outline. Wear and screws only where the real thing has them.
- What sticks out is modelled, what is flat is painted.
- Every item fills its slot and stands in the middle of it (`fit()`).
- In the hand an item shows its front to whoever holds it, and nothing of its body is below the picture. In an item frame it shows its front or its label (`in_hand()`; `AWAY` lists what points away from the player instead). To see all of them: self test `hands`.

## Done

- Processors, memory, disks, cards, power supplies, batteries, mainboards
- Discs, floppy disk, monitor, keyboard, mouse, laptops
- Desktop and tower cases, server
- Radios, tuner, scanner, amplifier, speaker, microphone, paddle, TNC, SDR, teletype, fax, printer, analyzer
- TV, studio camera, handheld camera, instant camera
- Antennas, hub, phone jack, serial port, all cables, USB sticks
- Moving heads of the beam antenna and the studio camera, which used to be drawn in code
- Weather add-on: transmitter, receiver, stick, disc (in its own repository)

## Left

- 0.18.0 recolored some parts for its new brands and shows the models in 24 animated explanations. Neither has been checked against these models.
- Faces of two boxes in one plane no longer flicker: apart() in make_assets.py. Check with python tools/check_models.py
- Self test radiocard works again (its radios had no free socket left).
- Memory labels have one color for each size, slim disks their own colors, the P55 board is brown.
