# Shield Surf

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/shield-surf"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Ride a shield down a hill, the way Link does. Jump, raise your shield while you are in the air, and you land on it and slide. Hold it up to keep riding; lower it to stop.

![A rider crouched on a wooden shield laid flat like a board, partway down a snowy hillside](screenshots/riding.jpg)

## Riding

- **Any shield** will do, in either hand: anything that blocks a hit can be ridden.
- **Slopes are the point.** Every block you drop adds speed, so a hillside carries you faster and faster, up to about three times a sprint. Flat ground gives nothing back and bleeds the speed off in a second or two.
- **You cannot ride uphill** on your own. A rise is a wall while you are on the shield; you stop against it and step off. On a lead is another matter.
- **Hop while you ride.** A jump keeps the shield under you, and a jump off a ledge lands with the ledge's worth of speed.
- **The shield is under your feet** from the moment the ride begins: look down and you are standing on it, face up, pointed the way you are going. Everyone watching sees it too, with you crouched on top.
- **Water ends the ride**, and so does standing still on the shield for half a second, unless you are on a lead.

## Behind a horse

On the flat, get a tow. Somebody else rides the horse; you tie a lead to it and hold on.

![A rider crouched on a shield, holding a lead tied to the saddled horse trotting ahead across open snow](screenshots/towed.jpg)

1. Click a horse, donkey or mule with a **lead**, with its rider already in the saddle or before they get on. Anything of the horse's kind that takes a saddle and a rider will do.
2. Let it walk a few blocks ahead, then **jump and raise your shield**, looking past the horse: a click on the horse itself unties the lead. You can wait on the shield for it to set off.
3. The lead goes taut at about five blocks and draws you along at the horse's pace, round corners and all.

- **One-block rises are no trouble** on the lead: you go up whatever the horse steps up. A higher one stops you, unless you hop it.
- **Sneak to let go.** The lead comes back to you and you coast to a stop. Lowering the shield stops you much sooner, with the lead still in hand.
- **The horse never feels you**, and at a gallop the lead holds. Get stuck behind a wall and it snaps at twelve blocks, as any lead does.
- **Pick your line.** The lead pulls you straight at the horse, so on a corner you cut inside it, over whatever is there. Lava ends the ride, and a cliff hurts as much as it ever did.
- **A horse nobody is riding** tows nobody.

## Behind a boat

The same lead works on water. While something has you in tow, the shield skims along the top of it.

![A rider crouched on a shield on open water, holding a lead tied to the boat somebody is rowing ahead](screenshots/afloat.jpg)

1. Click a **boat** or raft with a lead, with somebody else at the oars.
2. From the bank or a jetty, jump and raise your shield as it rows off. You can drop onto the water from a height: it breaks your fall.
3. **Sneak to let go.** You skim on for as long as your speed lasts, then sink. Lowering the shield drops you in at once.

- **Behind a big ship**: with [Big Boats](https://github.com/fatlard1993/big-boats) on the server, build a **fence** into the ship's stern and click that with the lead, in port or at sea. With a golem or an NPC at the helm you need nobody else. Big Boats itself needs Pandorical on every player's client.
- **You need somewhere dry to start from.** Once you are swimming, a raised shield will not lift you out.
- Water costs the shield nothing.

## Wear

Riding costs the shield a point of durability every half second on hard ground, until it breaks under you. Water, sand, snow and ice are free: the shield slides on them without scraping, and that counts the slabs, stairs and walls cut from packed ice bricks. An op can turn the wear off in Pandorical's server settings.

## Advancements

- **Shield Surfer**: ride a shield forty blocks without stopping.
- **Sleigh Ride**: be towed a hundred blocks in one ride.
- **Worn Through**: ride a shield until there is nothing left of it.

## For server owners

### Pandorical

Shield Surf runs server-side, beside [Fabric API](https://modrinth.com/mod/fabric-api), and [Pandorical](https://github.com/fatlard1993/pandorical) is required on the server: it is where the wear setting lives. Players need nothing installed, not even Pandorical. A player on a Pandorical client sees the setting in the mod menu; everyone rides the same.

### Development

Installing, and how the ride is built out of the game's own movement attributes, is in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
