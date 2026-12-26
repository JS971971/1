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
