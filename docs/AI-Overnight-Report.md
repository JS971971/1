# Overnight AI report

Four-player Commander, AI against AI, with the five table characters and politics on, at desktop strength (`max` Monte Carlo).
Decks are the Commander precons that come with Forge. The aim is decisions that look like a person made them, not a higher win rate.

Branch `ai-overnight`, started from `proliferate-table-ai` (46ca68fc), because that is where the table AI and the politics are.

## Judgement calls

- **Started from `proliferate-table-ai`, not `master`.** Master does not have the pod AI, the trials or the politics.
- **Memory between games is off in the test games**, so that one game does not colour the next. Politics inside a game is on.
- **The test machine is far slower than a gaming PC.** The search gets a time budget, so it plays fewer samples per decision here.
  Fixes are therefore made in the logic everybody uses, not by tuning the search.

## Results

24 games before and after fixes 1-19 on a gaming PC, same decks and seats. The counts come from the checks built into the test runner. A game goes its own way after the
first decision that differs, so small differences mean little.

| Per game, 24 games each | Before | After 1-11 | After 1-19 |
|---|---|---|---|
| A certain kill missed | 0.58 | 0.25 | 0.29 |
| Turn ended with a castable card and the mana for it | 2.17 | 1.96 | 1.67 |
| No land played although there was one | 0.21 | 0.08 | 0.12 |
| Turns per game | 42.5 | 35.5 | 37.7 |
| Crashed games | 0 | 4 | 4 |

The crashes were mine (fix 4), and cut those eight games short, which also lowers the other numbers in the last two columns a little. They are fixed (21): the four games now play to the end.
Of the seven kills missed after fix 19, I looked at five: four were not really missed (the creatures killed somebody else, or every attacker had to be paid for) and in the other the player gained life
in time.

Fixes 22-27 have only been replayed in eight of these games, on the slow machine: all eight finished. Eight games are too few for more than a rough check:

| Same eight games | Before | After 1-19 | After 1-27 |
|---|---|---|---|
| Turns with an attack | 50% | 44% | 49% |
| Combat damage to players per turn | 3.59 | 3.77 | 3.97 |
| A certain kill missed, per game | 0.25 | 0.38 | 0.25 |
| Turn ended with a castable card, per game | 2.50 | 2.12 | 3.12 |

The last line went up. Ten of the 25 are two cards that help the whole table (Minds Aglow, Alliance of Arms), kept in hand turn after turn.

### Left for another night

- "Tap or untap target permanent" never untaps the AI's own lands (Derevi).
- A madness spell with X is cast for X = 0.
- Xantcha, Sleeper Agent is never lent out.
- Artifact removal goes on mana rocks and unattached boots; the patience of fixes 14 and 23 covers creatures only.
- X is paid in full to steal a one-drop.
- The best defender runs alone into several blockers (Koma).
- No GitHub build has run for this branch. Everything was compiled and tested with a stand-in for the normal build.

## What was found, ranked

Six reviewers read six baseline games turn by turn, one topic each, and traced every finding to the code. The rank is how often it
happens times how dumb it looks at the table (1-5). "Seen" counts the six games; several causes hit far more cards than were seen.

| # | Mistake | Seen | Dumb | Status |
|---|---|---|---|---|
| 1 | A player who is dead on the board is not finished off | 5 | 5 | fixed (1) |
| 2 | Main phase 1 spends the mana on a sink (class levels with no creatures, a curse, Chaos Wand) while the creature or commander waits | 13 | 4 | fixed (11) |
| 3 | The commander stays in the command zone although it can be paid | 11 | 4 | fixed (11) |
| 4 | Board wipes: judged by the next seat only, never for -X/-X, cast before combat, Disk never cast | 9 | 5 | fixed (4) |
| 5 | The player with the least life is dogpiled, the leader is left alone (politics) | 6 | 3 | fixed (16) |
| 6 | Everybody attacks, nobody stays home, for a few points of damage | 9 | 3 | fixed (17) |
| 7 | "Choose three, may repeat" spells (the Confluences) can never be cast | 9 turns | 5 | fixed (7) |
| 8 | Instants cast in the own upkeep because some trigger is on the stack | 5 | 4 | fixed (8) |
| 9 | "Choose an opponent" gifts always go to the first player listed | 7 | 4 | fixed (10) |
| 10 | Removal on a commander that comes straight back | 6 | 4 | fixed (12) |
| 11 | Ramp rots in hand while the player is short on mana | 5 | 4 | fixed (11) |
| 12 | A creature whose enter trigger the AI does not know can never be cast (Kardur) | 5 turns | 5 | fixed (9) |
| 13 | "Attach to target creature" triggers equip the worst creature (64 equipment cards) | 3 | 5 | fixed (6) |
| 14 | Premium removal on the first 2/2 of the game | 2 | 4 | fixed (14) |
| 15 | Politics: a truce partner is robbed, truces broken for 2 damage, revenge threatened while dying, wipes not resented | 14 | 3-5 | fixed (15) |
| 16 | Removal on a player who dies this turn anyway | 2 | 5 | fixed (13) |
| 17 | Lands discarded while short on lands | 1 | 4 | fixed (19) |
| 18 | Lethal commander damage is not blocked (found in the code) | 0 | 5 | fixed (5) |
| 19 | Killing something that punishes the killer | 2 | 4 | left: about 40 cards, and in both cases it was the right target anyway |
| 20 | Whole attack called off because of one goaded creature | 12 | 4 | fixed (3) |
| 21 | A commander sent into a certain bad trade, a good double block refused | 2 | 3-5 | fixed (18) |
| 22 | Creatures with haste, or that come from casting a spell, made after combat | 2 | 5 | not reproduced: played correctly in two test boards, with and without the search; tests added as a guard |
| 23 | The only counterspell on a mana rock | 1 | 4 | fixed (20) |
| 24 | A spell that copies or answers a spell is chosen, then has no target (Narset's Reversal, five times in one game) | 5 | 4 | guarded / not reproduced (21) |

### Second round: found by reviewing the games played after fix 19

| # | What goes wrong | Seen | How dumb (1-5) | Status |
|---|---|---|---|---|
| 25 | Too passive since fix 17: free hits not taken at 39 life | 13% of turns, 6% before | 4 | fixed (22) |
| 26 | Removal kept too long since fix 14, or fired at once when the creature has a trigger | 4 | 4-5 | fixed (23) |
| 27 | The creature that would kill is tapped for a small ability before combat | 3 | 5 | fixed (24) |
| 28 | Of two players it can kill, it kills the one who was no danger | 1 | 5 | fixed (24) |
| 29 | A board wipe on the own winning board, with one opponent left | 1 | 5 | fixed (24) |
| 30 | Removal for X goes to the flyers and leaves the 27/27 with trample | 1 | 5 | fixed (25) |
| 31 | A free "you may" that makes the whole team bigger is declined | 1 | 5 | fixed (25) |
| 32 | Engines ("whenever you cast...") come after the cards that would feed them | 8 | 4 | not reproduced (27); a script slip corrected |
| 33 | Commander never cast because its "enters" effect is judged too early (The Mimeoplasm) | 1 card, 6 turns | 5 | fixed (26) |
| 34 | Free spells (discover, cascade) put in hand instead of cast | 2 of 6 | 4 | fixed (26) |
| 35 | Lands cycled away with four in play | 5 | 4 | fixed (26) |
| 36 | Fetch land takes a colour the hand does not need | 1 game | 4 | fixed (26) |
| 37 | Board wipes that are one mode of a spell, or marked "not for random decks", stay in hand | 1 | 4 | partly: branch and damage wipes fixed (27); the modal one not reproduced |

## Fixes

### 1. Finishing a player who is dead on the board

**Seen:** the AI picks one opponent to attack from board, grudges and style, and only asked whether *that* one could be killed.

- Before (game 100, turn 25): Celthric has 18 power ready. Mirelle is at 11 life with nothing untapped. The attack is split, 6 to
  Mirelle and 12 to Sutlin, and both live. In the test, a player at **3 life with an empty board** survived three free Hill Giants.
- After: the fewest attackers that kill through the best possible blocks are sent at that player, and the others attack or stay
  home as usual with the remaining players in mind. Two players can be finished in one turn.
- Limits: promises not to attack are kept, goaded creatures go where they must, and a kill that leaves the AI dead to the next
  player is not taken. The old all-out attack ignored that last point as well.

Code: `SureKill`, `AiAttackController.declareAttackers`. Tests: `PodAttackTest`.

### 2. Tapped lands come down when their mana is not needed

**Seen:** the land planner compared only which spells get cast in the next three turns, so "tapped land now, for free" and "tapped
land later, when it costs a mana" were the same to it.

- Before (game 100, turn 3): Garrick opens on Shivan Reef with nothing to cast and keeps Temple of Epiphany, which then enters
  tapped on the turn he wants to cast his commander.
- After: the Temple is the first land. When the hand can use the mana right now, the untapped land still comes first.

Code: `LandPlanner`. Tests: `PodManaTest`.

### 3. A forced attacker no longer calls off the whole attack

**Seen:** when a creature has to attack (goad, "attacks each combat if able") and the plan left it at home, the game refuses the
plan. The AI then threw the plan away and attacked with the forced creature only: 12 times in a single game with a goad commander.

- Before: a goaded Hill Giant is left out of the plan and a Serra Angel is in it. Result: the giant attacks and the angel stays home.
- After: the forced creature attacks, where the plan wanted it if that is legal, and everybody else attacks as planned.

Code: `AiController.repairAttack`. Tests: `PodAttackTest.aGoadedCreatureDoesNotCallOffTheAttackOfTheOthers`.

### 4. Board wipes are judged for the whole table

**Seen:** the AI hardly ever wiped when it should not. It simply could not use the wipes it held.

- Before: the rule for "destroy all" had a loop over the opponents that always ended with the first one, so a Wrath depended on
  whoever sits next: no creatures there meant no Wrath, whatever the other two had. "Damage all" looked only at the player with the least life,
  "-X/-X to all" was taken for a pump of the AI's own team, and an X paid in life was never chosen.
  - Game 108: Augusta holds Nevinyrral's Disk for 32 turns and Toxic Deluge at the end, and dies to ten 7/7s with both in hand.
  - Game 208, turn 28: Garrick wipes the board before combat, thirteen untapped creatures of his own included.
- After: one judge for destroy, damage, -X/-X, sacrifice and bounce adds up what everybody loses, with the leader and grudges counting
  for more, and asks how close the AI is to being run over. X is the size that pays best. A Disk is cast for the wipe it promises.
  Instants wait for the attack or the end step before the AI's turn.
- Creatures that go down with their own side's wipe attack first, at somebody who cannot block them, and the wipe follows after combat.
- One 1/1 or a bear per player is no reason to wipe any more, and the player who is ahead keeps the card.

Code: `WipeJudge` and the five `...AllAi` classes. Tests: `PodWipeTest`.

### 5. Lethal commander damage is blocked in every seat

**Seen:** in the code, not in a game. When a commander was about to deal its 21st damage, the AI sorted the attackers of the *first*
defender in turn order, which is itself in one seat out of three.

- Before: Craw Wurm with 16 commander damage dealt attacks an AI with three untapped Hill Giants. In two of three seats: no block, dead at 40 life.
- After: blocked wherever the AI sits.

Code: `AiBlockController.sortPotentialAttackers`. Tests: `PodCombatTest`.

### 6. A free equip goes to the creature that hits hardest

**Seen:** "When this Equipment enters, attach it to target creature you control" picked the *worst* creature, every time: the choice for
an effect without a hint in the card script is the one for a curse. 64 Equipment cards are written like that.

- Before (game 209, turn 27): Embercleave is flashed in during an attack and goes on Martok 2/2, next to Okaun 7/7.
- After: in combat an attacker, unblocked ones first; before combat a creature that can attack; then the one that hits hardest.

Code: `AttachAi.bestBearer`. Tests: `PodCombatTest`.

### 7. "Choose three, you may choose the same mode more than once" is castable

**Seen:** Fiery Confluence sat in Garrick's hand for all of game 208 and Riveteers Confluence for 17 turns of game 108. The AI needed three
*different* modes that are each worth a card at that moment. 23 cards are written like that.

- Before: an opponent at 6 life, or six Hill Giants across the table, and Fiery Confluence stays in hand.
- After: every combination is weighed, and a mode chosen three times counts as three times the effect: one damage to each creature is nothing, three is a
  board wipe. Drawing three is what is left when nothing else is worth it.

Code: `RepeatedModes`, `CharmAi`. Tests: `PodSpellTest`.

### 8. An instant is no longer fired because some trigger is on the stack

**Seen:** the AI knew not to cast instants in an upkeep, but only while the stack was empty. At a table of four somebody's trigger is on the
stack almost every upkeep.

- Before (game 209, turn 29): Augusta spends five of six mana in her own upkeep on Perplexing Test, in answer to a trigger that does not concern
  her, and has nothing left for her turn. Reproduced with Murder: cast 3 times out of 3.
- After: triggers that are not aimed at the AI and threaten nothing of its count as an empty stack: 0 out of 3. A creature in trouble is still saved.
  Abilities that cost mana wait for the main phase as well.

Code: `AiController.nothingToAnswer`. Tests: `PodSpellTest` (upkeep).

### 9. An unknown "enters" trigger no longer bans the card

**Seen:** "I do not know what this trigger does" was treated as "this is bad for me", so a creature with one was refused on every turn of every
game. About 40 cards, 16 of them legends.

- Before (game 201): Garrick never casts his commander Kardur, not even at 9 life when it would have sent the lethal attack to somebody else.
- After: cast like any other creature.

Code: `AiController.isUnknownRatherThanBad`. Tests: `PodSpellTest`.

### 10. "Choose an opponent" looks at the opponents

**Seen:** 7 of 7 such choices went to the first player in turn order: six creatures given to Garrick in game 209, by players who were angry with him.

- After: what follows decides. A gift goes to whoever is the least danger, something bad to whoever is ahead or has it coming, and not to
  a player the AI has promised to leave alone.

Code: `ChoosePlayerAi`. Tests: `PodSpellTest.aGiftGoesToWhoeverIsTheLeastDanger`.

### 11. The mana of a turn goes to the best thing it can buy

**Seen:** the most frequent mistake of all. Creatures wait for the second main phase, so in the first one the AI only chose among what does not:
class levels, curses, a Chaos Wand, a creature dashed for three damage. That took the mana. 13 turns in six games, and on 11 turns more
the commander stayed in the command zone for something smaller.

- Before (game 100, turn 18): Mirelle, no creature in play and hit every turn, pays five mana for two levels of Barbarian Class, "creatures you control
  have haste". Her commander and a 4/4 were castable.
- After: a play that does nothing for this turn's combat has to leave the mana for the best permanent that is waiting (creature, commander, planeswalker, a Disk,
  a mana rock when mana is short), or wait itself. A class level that only helps creatures is not bought without any.
- The commander comes before any old creature of the same size, less so with every recast. Ramp comes first while the hand cannot be cast, more so
  without a land in hand (game 201: Thought Vessel held for 26 turns on three lands).

Code: `ManaPriority`, `ClassLevelUpAi`. Tests: `PodManaTest`.

### 12. Removal looks past a commander that will be back next turn

**Seen:** six removal spells hit a commander, four of them for nothing. The value of a target took no account of the command zone,
and neither did the search: a commander sent away looked as gone as any other creature.

- Before (game 208, turn 19): Garrick has Hostility 6/6, the eleven tokens it made, and his 3/3 commander. Augusta puts Banishing
  Light on the commander, he casts her again next turn, and Augusta goes from 42 to 3.
- After: the spell takes the creature that stays gone. A commander counts for half when its owner can pay for it next turn, more
  for every mana missing, and in full when it is attacking the AI or close to 21 commander damage. The search now also sees that
  an opponent's commander in the command zone is not lost.

Code: `CommanderReturn`, `ComputerUtilCard.evaluateRemovalTargetPriority`, `TableView.adjust`. Tests: `PodRemovalTest`.

### 13. Nothing is spent on a player who dies this turn

**Seen:** the most costly single turn in the logs.

- Before (game 209, turn 39): Mirelle is at 3 life with everything tapped, and Augusta has three 1/1 flyers ready. First she destroys an
  enchantment and an equipment of Mirelle's, six mana and two cards, then she kills her. Next turn the last opponent plays the
  enchantment that wins him the game, and she has nothing left for it.
- After: from her first main phase until blocks, the permanents of a player who is certain to die are the last choice for removal, theft,
  tapping and the like. When nothing else is worth it, the spell is kept. The search follows the same rule.

Code: `DyingPlayers`, `AiController.getDyingPlayers`. Tests: `PodRemovalTest`.

### 14. Cheap removal is kept for something that matters

**Seen:** every cheap exile spell of the four fully reviewed games was gone within a round of being drawn. The odds of casting one went up the
cheaper it was, and were rolled again at every chance in every player's turn.

- Before (game 100, turn 7): Garrick, in his *own* end step, casts Path to Exile on a 2/2, the only creature on the table. Everybody is at 40.
  In the test, Doom Blade goes on the first Hill Giant in 10 of 10 rounds.
- After: at a table of several opponents an instant waits for a creature that is worth it (about a 5/5 or a 4/4 flyer), and the bar is lower
  from turn ten on. No waiting when the AI is under half its life, when the creature is attacking it for a good part of its life or is
  blocking, or when a card would be discarded. Never in the own end step for nothing. The search follows the same rule.
- Baneslayer Angel still gets the Path in 9 of 10 rounds or more. Duels are unchanged.

Code: `RemovalPatience`, `ComputerUtilCard.useRemovalNow`. Tests: `PodRemovalTest`.

### 15. A deal means something, and a board wipe is not forgotten

**Seen:** the table talk is the best part of these games, so it hurts most when the play does not fit it.

| Before | After |
|---|---|
| Game 209, turn 34: Mirelle offers a truce, Augusta accepts, "a pleasure doing business", and in the same main phase Mirelle takes her best creature. The promise only covered attacks | While a truce holds, the partner's things are the last choice for removal and theft, unless the partner is running away with the game |
| Turn 36: Augusta breaks a truce for two damage and gets 13 back. One turn in eight for nothing | A promise is broken to kill or to stop a runaway leader, by those whose character allows it |
| Game 208, turn 31: life 5 > -8, "Felt that. Your turn next, Celthric" | The remark comes after the life total is settled, and only from the living |
| Game 100: two commanders and a whole board wiped, nobody minds. A creature borrowed for a turn: "holds a grudge" | Losses to a wipe or an edict are held against the caster, half as much when they lost something too, not at all when they lost more. A loan counts for less than half |

**Theft** also looks at all types of permanents now. Before (game 108, turn 35): a 0/1 insect under Darksteel Mutation was stolen next to a Sol Ring.

Code: `TablePolitics`, `ComputerUtilCard`, `ControlGainAi`. Tests: `PodPoliticsTest`, `PodRemovalTest.theBestThingIsStolenWhateverItsType`.

### 16. Who gets attacked: the open leader, not whoever is a point behind

**Seen:** 40 of 57 attacks went at the lowest life total. In game 201, 10 of the 12 attacks before turn 27 hit Celthric, who had four lands and a 2/2, because
he had been a point below the others early on. Sutlin, who won the game with every creature tapped, took 2 damage.

- The bonus for "the weakest" was all or nothing and went to 39 life against 40. Now it grows as life falls below two thirds, and is
  full for somebody who can be killed.
- An opponent with no untapped creature is a free hit, and counts as one. Even the opportunist takes it from the leader.
- While somebody is running away with the game nobody looks for an easier target, and the further ahead, the more it weighs. It
  was a fixed amount that the "easy target" bonus always outweighed.
- Unchanged: a player who can be finished is finished, and the characters keep their tastes and grudges.

Code: `AiAttackController.choosePreferredDefenderPlayer`, `TablePolitics.bonus`. Tests: `PodPoliticsTest`.

### 17. Damage dealt is weighed against damage invited

**Seen:** 9 turns in six games. Nobody stayed home for a few points of damage, whatever the character.

- Before (game 108, turn 32): Sutlin, the careful one, attacks for 9 with everything, his 1/4 deathtouch commander included. Garrick takes 24
  off him in return and he is out five turns later.
- Why: an AI whose deck costs 3 mana on average or less counts as aggressive and only keeps blockers when it would *die* otherwise. The average
  was cut to a whole number, so 3.84 counted as 3, and 150 of the 184 Commander precons were "aggressive".
- After: with several opponents only the aggressive character plays like that. The others compare what an attacker deals with what it
  would have stopped, and count a third of what the second and third opponent could add. A flyer nobody can block still attacks.

Code: `AiAttackController.notNeededAsBlockers`, `ComputerUtil.predictNextCombatsRemainingLife`. Tests: `PodAttackTest`.

### 18. Trades: not a commander for a rat, but two for one is fine at 40 life

- Before (game 108, turn 17): Garrick's only creature, his 3/3 commander, attacks into three 1/1s with deathtouch, although Mirelle has no
  untapped creature. After: he attacks Mirelle. Not sent into a blocker that kills it alone and is worth much less, as long as there are
  enough such blockers and the attack is not all-out.
- Before (game 108, turn 29): a 7/7 that copies itself when it connects goes unblocked past a 5/4 and a 2/4, who kill it together. That
  engine wins the game. The margin for a trade was made for 20 life and doubled at 40, so the healthier the AI, the worse its blocks. After: it
  depends on the share of life left. (In the test: blocked in 10 of 10 games, before in 3.)
- A plain bug next to it: one attacker that could not be ganged up on ended the search for all the others. This one, and the margin, change games with
  two players too.

Code: `AiAttackController.isBadTrade`, `AiBlockController`. Tests: `PodAttackTest`, `PodCombatTest`.

### 19. Lands are not thrown away while they are needed

- Before (game 201, turn 9): Celthric has three lands, has to discard two of nine cards, and discards two lands. He misses two land drops and dies on four
  lands with two six-drops in hand. The rule, "more than one land in hand and more than two in play", is right for a cheap deck in a duel.
- After, in Commander and with several opponents: lands stay until there are enough for the best card in hand and the commander (five at least, seven at most). When
  a land does go, it is the worst one, not the first.

Code: `AiController.chooseCardsToDiscard`. Tests: `PodManaTest`.

### 20. A counterspell is kept for what matters

- Before (game 209, turn 13): Garrick spends the only Counterspell he will see on an unkicked Skyclave Relic. Every spell of three mana or more was
  countered, always; with three opponents that means the first one.
- After: with several opponents it is for spells that hit the AI or its spells and creatures, and for about five mana or a creature of that size. The bar is lower for the
  leader, higher for a partner in a truce, and gone below half life. The search follows the same rule. Counters that cost no card are not held back, and
  in a fight between counterspells the spell they are about is what counts, always when it is the AI's own.

Code: `CounterPatience`, `CounterAi`. Tests: `PodSpellTest`.

### 21. Two crashes, found by playing the games again

Replaying the games was worth it: with fix 4 in, **4 of 24 games ended in a crash**. None of the games before my changes did.

- **Mine (fix 4):** "sacrifice *those* creatures at the end of the turn" uses the board-wipe code without saying what kind of card it is for, and the new
  wipe rules did not expect that. Fixed: they look at the cards that are named.
- **An old one:** is this ritual good for the copy spell, which is good for the other ritual, which is good for the copy spell...? The question never ended. The AI
  lost that decision, not the game. Now a ritual that only pays for another ritual does not count.
- Item 24 (Narset's Reversal and Fury Storm chosen without a target, eight times in the old games): I could not build a board on which it happens. There is a
  safety net now that aims such a spell at the spell it answers. Its test passes on the old version too, so take this one as unproven.

Code: `WipeJudge.toll`, `ManaAi.doManaRitualLogic`, `AiController.aimAtTheStack`. Tests: `PodWipeTest`, `PodSpellTest`.

### 22. Not so timid: life is there to be used

Fix 17 overshot. In the 24 games after it, turns without an attack although an opponent had nothing untapped went from 6% to 13%, and combat damage per turn
fell by 17%.

- Before (game 1016, turn 24): Sutlin has 39 life and two 2/2s at home. Garrick has no creature, and his commander, a planeswalker, has loyalty 2. No attack.
- After: a point of life counts for 0.4 while plenty is left and for a full point below 40% of the starting life. Finishing a planeswalker that nobody guards, and "whenever
  this attacks" triggers, count as well.

Code: `AiAttackController.notNeededAsBlockers`. Tests: `PodAttackTest` (attacks at 40 life, stays home at 12).

### 23. Patience with removal, second try

Fix 14 had a hole and a wall that was too high.

- **The hole** (game 1014, turn 12): Unholy Heat on a 2/2 while its own "draw a card" was on the stack. The card was drawn anyway. Only a spell that somebody uses *on* the
  creature is a reason to hurry now.
- **The wall** (game 1003): Bituminous Blast in hand for 33 turns next to a 4/4 that doubles its counters. It scored 236, the bar was 245, and it came back as a 14/14. Now what
  grows counts for more, the bar comes down turn by turn, and it is lower for a spell that draws a card or cascades, and when the mana has no other use.

Code: `RemovalPatience`. Tests: `PodRemovalTest`.

### 24. First the kill, then the rest

Three gaps in fix 1, all of them the kind of thing a table talks about afterwards.

- **Tapped before combat** (game 1000, turn 28): Celthric's 11/12 flyer could kill Sutlin, who was at 10 without a flyer, while another creature killed Mirelle. He paid {W} and tapped it
  for a +1/+1 counter instead. Sutlin lived and killed two turns later. Now a creature needed for a kill is not tapped before the attack, nor is one that has a free hit, for a
  counter, some life or a scry.
- **The wrong one of two** (game 1000, turn 30): Sutlin, at 10 life, kills Garrick over a grudge and leaves Celthric with his 13/14 flyer. She is dead a turn later. Now a kill that keeps the AI alive
  comes first; grudges decide between equals.
- **Wiping a won game** (game 1013, turn 37): last opponent at 6 life, five attackers, almost no blocks. Augusta casts Cleansing Nova first. Now the wipe waits until after the attack.

Code: `KillFirst`, `SureKill`. Tests: `PodAttackTest`.

### 25. Removal for several creatures, and a free bonus

- **The 27/27 left standing** (game 1018, turn 35): Mirelle, at 4 life, exiles a 5/5 and a 3/3 flyer with Curse of the Swine and dies to a 27/27 with trample. "Creatures I cannot block" were
  the only ones considered, and X was cut to match. Now trample counts by what gets through the blockers, and a spell with several targets takes the best of all.
- **"You may" worth 12 damage** (game 1016, turn 28): Tanazir Quandrix may make the whole team bigger for free, and the AI always said no to this kind of effect. Now it adds up
  what the team gains.

Code: `ComputerUtilCard`, `ChangeZoneAi`, `DestroyAi`, `AnimateAllAi`. Tests: `PodRemovalTest`, `PodCombatTest`.

### 26. Commanders, colours, free spells and lands

- **The commander that was never cast** (game 1018): The Mimeoplasm could be paid for on six turns. Its last step copies "one of the cards exiled this way", and as nothing is exiled before it is cast, the
  answer was always no. If it did get cast it said no again and died as a 0/0. Now only the first choice is judged, and it comes in as the bigger creature with the counters.
- **Free Sol Ring** (game 1002, turn 22): found by discover, put in hand, and paid for afterwards, because "creatures and rocks can wait for the second main phase" was read as
  "no". An offer that is now or never is not put off any more.
- **Cycled lands** (game 1011, turn 16): with three lands in play a land with cycling was cycled, and three land drops missed later on. Such a land is played while the hand or the commander
  needs lands (same number as fix 19).
- **The wrong basic** (game 1009): no black source, black cards in hand and a black commander, and Evolving Wilds fetched something else. No black for 28 turns. A colour that is needed and
  missing altogether now comes first. Only for basic lands; dual lands are chosen as before.

I put these four in one commit, against my own rule of one at a time: they touch the same few lines and were tested together.

Code: `AiController`, `DiscoverAi`, `PermanentAi`, `ChangeZoneAi`. Tests: `PodManaTest`, `PodSpellTest`.

### 27. Every kind of wipe follows the same rules

- **Behind a "branch"** (game 1015, turn 37): Kirtar's Wrath ("destroy all creatures; threshold: ...") was always cast, with no look at the board. The AI's own 7/7 went down without attacking first.
- **Damage wipes** (game 1004, turn 42): judged like the others since fix 4, but cast before combat even when the AI's own creatures died with the rest.
- Both now wait until the doomed creatures have attacked, and a branch wipe is only cast when it is worth it.
- Item 37, the wipe with two modes that stayed in hand: on a rebuilt board the AI casts it in time, with and without the search. The test stays as a guard, but whatever
  happened in game 1018 is not explained.
- Item 32, engines after what feeds them: also played correctly on two rebuilt boards. I corrected the slip the reviewer found (the bonus for "whenever you cast" permanents read the wrong
  card, so nobody ever got it).

Code: `WipeJudge`, `BranchAi`, `DamageAllAi`, `ComputerUtilAbility`. Tests: `PodWipeTest`, `PodManaTest`.
