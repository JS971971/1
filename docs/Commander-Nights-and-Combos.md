# Commander Nights, and an AI that finds combos

## Commander Nights

A season of Commander with the same five people: Celthric, Sutlin, Augusta, Garrick and Mirelle. In the desktop app it is the
second group of the home screen.

1. **Rule zero.** Bring one of your Commander decks or a preconstructed one, and settle how the group plays:
   *Kitchen Table* (precon strength, nobody plays a combo), *Tuned Decks* (combos from turn seven) or *No Holds Barred*.
2. **Eight nights.** Every night there are three tables to choose from: three guests each, a house rule (Treasure Night, One at a
   Time, Commanders' Ball ...) and something to go for (a bounty, a kill with commander damage, a big finish).
3. **Points.** 5, 3, 2 and 1 for the places, one for every player you knock out yourself, and the points of the night's goal.
   The two who are not at your table play somewhere else.
4. **Everybody tunes their deck.** You are offered cards that go with your commander, answers to what beat you, loot from decks you
   knocked out, or the missing card of a combo, and you say what goes out for it. The others do the same: more wipes after they lost
   to a wide board, more answers after a combo. If the group is fine with combos each of them works on one, a card a night, and people
   talk: watch the rumours.
5. **The final.** The three best of the others and you, everything counts twice. The champion is in the hall of fame and comes back
   next season with the same deck.

The characters keep the grudges of earlier games (see `table-memory.txt`); point at a portrait to see what they think of you.
The season is saved in `commander-nights.json` in the user folder after every step.

"Save a copy to my decks" puts the season's deck into the deck editor, "Bring my edited version" takes it back, with the same commander.

Code: `forge.gamemodes.nights` (no user interface in there), `forge.screens.home.nights` (desktop), `forge.screens.nights` (phone and tablet).

## How the AI finds combos

`ComboSeeker` does not know any combo. It plays short lines of the AI's own cards in copies of the game and compares positions: when a line comes
back to a position that is at least as good in every respect and better in one, the steps in between can be repeated for ever.
What a round gives decides what it is good for: damage, drain or mill until nobody else is left, mana for a finisher that has been tried out,
life for something that is paid with it, creatures until there are enough to attack everybody.

- Only cards that look like part of a machine are tried: complete combos of `ai-combos.txt` and the two Commander lists, and cards that untap, copy,
  sacrifice, return, flicker, drain or make a lot of mana. A loop of cards on no list is found as well, custom cards included.
- Libraries and other people's hands are shuffled in the copy, so it does not play with what it cannot know.
- A mana loop is played three times and then taken as read. Everything else is played out, so it can be answered.
- When somebody breaks the loop the position does not add up any more, and the AI stops.

Settings, in the files of `res/ai`: `COMBO_SEEKING`, `COMBO_SEEK_TENTHS`, `COMBO_FROM_TURN` (99 = never).

Measuring: `forge.ai.EdhComboLab [filter] [duel|pod|both] [-v]` deals 52 well known combos and says which the AI wins with.
`forge.gamemodes.nights.NightsSoak <games> <seed>` plays whole nights, AI against AI.
