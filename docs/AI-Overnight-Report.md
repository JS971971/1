# Overnight AI report

Four-player Commander, AI against AI, with the five table characters and politics on, at desktop strength (`max` Monte Carlo).
Decks are the Commander precons that come with Forge. The aim is decisions that look like a person made them, not a higher win rate.

Branch `ai-overnight`, started from `proliferate-table-ai` (46ca68fc), because that is where the table AI and the politics are.

## Judgement calls

- **Started from `proliferate-table-ai`, not `master`.** Master does not have the pod AI, the trials or the politics.
- **Memory between games is off in the test games**, so that one game does not colour the next. Politics inside a game is on.
- **The test machine is far slower than a gaming PC.** The search gets a time budget, so it plays fewer samples per decision here.
  Fixes are therefore made in the logic everybody uses, not by tuning the search.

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
