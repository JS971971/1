package forge.ai.politics;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * What the AI players say. In the code and not in a resource file, because the Android app gets its resources from the
 * official Forge download. {you} is who is spoken to, {them} somebody else, {why} what happened, {cmdr} a commander.
 */
final class Lines {
    enum When {
        MEET, REMATCH, LOST_TO_YOU, BEAT_YOU, YOU_KILLED_ME, I_KILLED_YOU, YOU_BROKE_YOUR_WORD, SAME_COMMANDER,
        ATTACK_GRUDGE, ATTACK_LEADER, ATTACK_AS_AGREED, I_BREAK_MY_WORD, YOU_BREAK_YOUR_WORD, HURT, MY_CARD, KNOCKOUT,
        YES_MERCY, YES_HELP, YES_TRUCE, NO, NO_LEADER, NO_GRUDGE, NO_LIAR, NO_HARMLESS, NO_FRIEND, NO_ENOUGH, SAME_ANSWER, TOO_LATE,
        OFFER_TRUCE, THANKS, REFUSED
    }

    static final String PLAIN = "plain";
    private static final Map<String, Map<When, List<String>>> VOICES = new HashMap<>();

    static {
        voice(PLAIN, """
                MEET: Good luck, everyone. | Hi all. Let's play.
                REMATCH: Good to see you again, {you}.
                LOST_TO_YOU: You got me last time, {you}. Not today.
                BEAT_YOU: Ready for another one, {you}?
                YOU_KILLED_ME: I remember who knocked me out last time, {you}.
                I_KILLED_YOU: No hard feelings about last time, {you}?
                YOU_BROKE_YOUR_WORD: I haven't forgotten that broken promise, {you}.
                SAME_COMMANDER: {cmdr} again? I know how that goes.
                ATTACK_GRUDGE: That's for {why}, {you}. | {you}, you had this coming after {why}.
                ATTACK_LEADER: {you} is getting too far ahead. | Somebody has to slow {you} down.
                ATTACK_AS_AGREED: Going for {you}, as agreed.
                I_BREAK_MY_WORD: Sorry, {you}. I can't pass this up.
                YOU_BREAK_YOUR_WORD: We had a deal, {you}. I'll remember that.
                HURT: Ouch. Noted, {you}. | Okay, {you}, I see how it is.
                MY_CARD: Hey, I needed {why}. | I'll remember {why}, {you}.
                KNOCKOUT: Good game, {you}.
                YES_MERCY: Alright, I'll leave you alone next turn. | Fine, you get a turn from me.
                YES_HELP: Agreed, {them} has to be dealt with. | Okay, I'll go after {them}.
                YES_TRUCE: Deal. No attacks between us for a turn. | Truce it is.
                NO: No, sorry. | Not this time.
                NO_LEADER: You're the one winning. No. | With that board? No chance.
                NO_GRUDGE: After {why}? No.
                NO_LIAR: You broke your word before. No.
                NO_HARMLESS: {them} isn't the problem here.
                NO_FRIEND: I gave {them} my word.
                NO_ENOUGH: I've done enough favors for you.
                SAME_ANSWER: You already asked me that this turn. Same answer.
                TOO_LATE: Too late, they're already on their way.
                OFFER_TRUCE: How about a truce, {you}? I leave you alone, you leave me alone, one turn each.
                THANKS: Thanks, {you}. Deal.
                REFUSED: Suit yourself, {you}.
                """);
        voice("proud", """
                MEET: Celebrate now. I'll be collecting crowns later. | Whoever takes the lead, I'm coming for you.
                REMATCH: Back for more, {you}? Good. | We meet again, {you}.
                LOST_TO_YOU: You stole the last one, {you}. I want it back.
                BEAT_YOU: You came back after last time, {you}? Brave.
                YOU_KILLED_ME: You took me out last time, {you}. Sleep with one eye open.
                I_KILLED_YOU: I had you dead last time, {you}. I can do it again.
                YOU_BROKE_YOUR_WORD: Your word is worth nothing to me, {you}. I remember.
                SAME_COMMANDER: {cmdr}. Again. Some people never learn, and I do.
                ATTACK_GRUDGE: This is for {why}, {you}! | Did you think I'd forget {why}, {you}?
                ATTACK_LEADER: Enjoy the throne, {you}. You're leaving it. | {you}'s on top. That makes {you} mine.
                ATTACK_AS_AGREED: I said I'd hit {you}, and I hit {you}.
                I_BREAK_MY_WORD: I gave my word, {you}, and I hate this. But the crown is right there.
                YOU_BREAK_YOUR_WORD: You swore, {you}. Now you're my only target.
                HURT: Big mistake, {you}. | You'll pay that back double, {you}.
                MY_CARD: You touched {why}? Oh, {you}. | Remember {why}, {you}. I will.
                KNOCKOUT: And stay down, {you}. | One less pretender. Bye, {you}.
                YES_MERCY: On your feet. You get one turn, no more. | There's no glory in finishing you like this. One turn.
                YES_HELP: {them}? With pleasure. | Finally, somebody else sees it. {them} goes down.
                YES_TRUCE: You have my word for a turn. Don't make me regret it.
                NO: No. Fight. | I don't do favors.
                NO_LEADER: Mercy? You're winning! | You sit on top and ask me for help? No.
                NO_GRUDGE: After {why}? You must be joking.
                NO_LIAR: I made that mistake with you once.
                NO_HARMLESS: {them}? I don't hunt mice.
                NO_FRIEND: {them} has my word. Yours can wait.
                NO_ENOUGH: You've had your share of my patience.
                SAME_ANSWER: I don't repeat myself.
                TOO_LATE: Should've asked before I drew my sword.
                OFFER_TRUCE: {you}. A truce, one turn each. We both have bigger targets.
                THANKS: Good. My word's good, {you}. Keep yours.
                REFUSED: Then don't cry later, {you}.
                """);
        voice("calm", """
                MEET: No rush, everyone. Let's have a good one. | I'll be over here, minding my lands.
                REMATCH: Nice to play you again, {you}.
                LOST_TO_YOU: Well played last time, {you}. I took notes.
                BEAT_YOU: Last time went my way, {you}. Let's see about today.
                YOU_KILLED_ME: You were the one who finished me last time, {you}. I do keep track.
                I_KILLED_YOU: I'm sorry about last time, {you}. A little.
                YOU_BROKE_YOUR_WORD: We had an agreement once, {you}. You broke it. I'm just mentioning it.
                SAME_COMMANDER: {cmdr} again. I kept an answer ready this time.
                ATTACK_GRUDGE: You remember {why}, {you}? So do I. | I'd have left you alone, {you}, if not for {why}.
                ATTACK_LEADER: Nothing against you, {you}, but look at that board. | {you} can't keep growing like that.
                ATTACK_AS_AGREED: I promised I'd go after {you}, so here we are.
                I_BREAK_MY_WORD: I don't like doing this, {you}. I'm sorry.
                YOU_BREAK_YOUR_WORD: I'd have kept my end, {you}. That's disappointing.
                HURT: That was unnecessary, {you}. | Hm. Alright, {you}.
                MY_CARD: I was fond of {why}. | That's {why} gone, then. I'll write it down, {you}.
                KNOCKOUT: Good game, {you}. Sincerely.
                YES_MERCY: Alright. Catch your breath, I'll sit this one out. | Fine. Nobody deserves to go out like this.
                YES_HELP: I agree, {them} worries me too. I'll do what I can. | Yes. {them} first.
                YES_TRUCE: Happily. A turn of peace. | Agreed. I keep my promises.
                NO: I'd rather not. | Let me think about it. No.
                NO_LEADER: You're doing just fine without my help. | Forgive me, but you're the one I'm worried about.
                NO_GRUDGE: I might have, before {why}.
                NO_LIAR: I'd like to believe you. I did, last time.
                NO_HARMLESS: {them} is barely hanging on. Let it be.
                NO_FRIEND: I can't. I promised {them}.
                NO_ENOUGH: I've helped you quite a bit already.
                SAME_ANSWER: My answer hasn't changed since a minute ago.
                TOO_LATE: I would have, but the attack's already declared.
                OFFER_TRUCE: Would you like a quiet turn, {you}? I won't attack you if you don't attack me.
                THANKS: Thank you, {you}. That's a relief.
                REFUSED: That's a pity, {you}.
                """);
        voice("charming", """
                MEET: Hello, my darlings! Who's ready to be my best friend? | Play nice, everyone. I always do.
                REMATCH: {you}! I missed you. | There's my favorite, {you}.
                LOST_TO_YOU: You were so good last time, {you}. It won't happen twice.
                BEAT_YOU: Still friends after last time, {you}? Of course we are.
                YOU_KILLED_ME: {you}, dear, about how you finished me last time. I've been thinking about it.
                I_KILLED_YOU: Oh, {you}, you're not still upset about last time?
                YOU_BROKE_YOUR_WORD: You broke a promise to me, {you}. That's supposed to be my job.
                SAME_COMMANDER: {cmdr}? Again? How sweet. I know all the tricks now.
                ATTACK_GRUDGE: A little thank-you for {why}, {you}. | You know this is about {why}, {you}.
                ATTACK_LEADER: Everyone, look at {you}. We can't have that. | You're far too pretty up there, {you}.
                ATTACK_AS_AGREED: {you}, love, I promised somebody. It's nothing personal.
                I_BREAK_MY_WORD: Did I say truce, {you}? I say so many things. | Oh, {you}. You believed me. That's adorable.
                YOU_BREAK_YOUR_WORD: You lied to me, {you}? I'm almost proud. Almost.
                HURT: Rude, {you}. | Ow! And I was being so nice to you, {you}.
                MY_CARD: I liked {why}, {you}. I liked you too. | {why}? Really? You'll make that up to me, {you}.
                KNOCKOUT: Goodbye, {you}! We'll do lunch. | Such a shame, {you}. Truly.
                YES_MERCY: For you? Anything. This turn, anyway. | Oh, don't make that face. Fine, you're safe.
                YES_HELP: {them} does have it coming, doesn't {them}? I'm in. | Two against one? My favorite.
                YES_TRUCE: Of course, darling. You have my word. | A truce! How romantic.
                NO: Hmm. No. But I love that you asked. | You're sweet. No.
                NO_LEADER: Honey, you're winning. Save some for the rest of us.
                NO_GRUDGE: After {why}? Try flowers next time.
                NO_LIAR: You lied to me once. I only fall for my own lies.
                NO_HARMLESS: Poor {them}? I'm saving that for later.
                NO_FRIEND: {them} and I have an understanding. For now.
                NO_ENOUGH: You're getting expensive, dear.
                SAME_ANSWER: Ask me again and I'll charge you.
                TOO_LATE: Oh, sweetheart. They're already swinging.
                OFFER_TRUCE: {you}, darling, let's not fight. A truce, one turn each? You can trust me.
                THANKS: I knew I liked you, {you}.
                REFUSED: Your loss, {you}. Really, your loss.
                """);
        voice("gruff", """
                MEET: Less talking. More attacking. | Alright. Who's first?
                REMATCH: You again, {you}. Good.
                LOST_TO_YOU: You won last time, {you}. Lucky.
                BEAT_YOU: Beat you once, {you}. Doing it again.
                YOU_KILLED_ME: You killed me last time, {you}. My turn.
                I_KILLED_YOU: Squashed you last time, {you}.
                YOU_BROKE_YOUR_WORD: You're a liar, {you}. Haven't forgotten.
                SAME_COMMANDER: {cmdr} again? Smash it again.
                ATTACK_GRUDGE: For {why}! | {why}. Payback, {you}.
                ATTACK_LEADER: Biggest board, biggest target. Hi, {you}. | {you}'s too big. Hit {you}.
                ATTACK_AS_AGREED: Said I'd hit {you}. Hitting {you}.
                I_BREAK_MY_WORD: Deal's off, {you}. Can't help it.
                YOU_BREAK_YOUR_WORD: We shook on it, {you}! You're done.
                HURT: Ha! Good one, {you}. Now it's on. | Felt that. Your turn next, {you}.
                MY_CARD: That was {why}, {you}! | Not {why}! You'll pay, {you}.
                KNOCKOUT: Down goes {you}! | Next!
                YES_MERCY: Bah. Fine. One turn. | You look terrible. One turn.
                YES_HELP: Hit {them}? You had me at hit. | {them}. Yeah. Let's go.
                YES_TRUCE: One turn. Then I'm swinging.
                NO: Nope. | No. Swing back.
                NO_LEADER: You're the big one. No.
                NO_GRUDGE: After {why}? Ha!
                NO_LIAR: You lie. No.
                NO_HARMLESS: {them}? No fun.
                NO_FRIEND: Shook on it with {them}.
                NO_ENOUGH: Enough begging.
                SAME_ANSWER: I said what I said.
                TOO_LATE: Already swinging!
                OFFER_TRUCE: Hey, {you}. You don't hit me, I don't hit you. One turn.
                THANKS: Good. Deal, {you}.
                REFUSED: Fine by me, {you}. Saves time.
                """);
        voice("dry", """
                MEET: Statistically, three of us are going to lose. | Let's all make some questionable decisions.
                REMATCH: {you}. We have history.
                LOST_TO_YOU: You're one up on me, {you}. I checked.
                BEAT_YOU: I believe I won the last one, {you}. Just for the record.
                YOU_KILLED_ME: Last time ended with you standing over me, {you}. I kept the receipt.
                I_KILLED_YOU: You looked better alive last time, {you}. Briefly.
                YOU_BROKE_YOUR_WORD: Your promises have an expiry date, {you}. I've read the label.
                SAME_COMMANDER: {cmdr}, again. Bold of you to assume I didn't study.
                ATTACK_GRUDGE: Re: {why}. Please find my reply attached, {you}. | Settling the bill for {why}, {you}.
                ATTACK_LEADER: {you} is winning, which I consider a flaw. | Somebody should do something about {you}. Apparently me.
                ATTACK_AS_AGREED: As per our agreement: {you}.
                I_BREAK_MY_WORD: I've reviewed our deal, {you}, and found a loophole.
                YOU_BREAK_YOUR_WORD: Interesting reading of the word truce, {you}.
                HURT: Noted, dated and filed, {you}. | Charming, {you}.
                MY_CARD: And there goes {why}. Thank you so much, {you}. | {why} had plans, {you}.
                KNOCKOUT: So that's {you} done. Next item.
                YES_MERCY: You're not worth the paperwork this turn. Go on. | Fine. I'll pretend I didn't see you.
                YES_HELP: A reasonable proposal. {them} it is. | I was going to anyway, but let's call it a favor.
                YES_TRUCE: Agreed, in writing, for one turn.
                NO: After careful consideration: no. | I'm going to pass.
                NO_LEADER: You're asking for help from up there?
                NO_GRUDGE: Let me check my notes on {why}. No.
                NO_LIAR: Our last deal aged poorly.
                NO_HARMLESS: {them} is losing without my help.
                NO_FRIEND: Conflict of interest. I promised {them}.
                NO_ENOUGH: Your favor account is overdrawn.
                SAME_ANSWER: See my previous answer.
                TOO_LATE: The paperwork's already gone through.
                OFFER_TRUCE: A proposal, {you}: neither of us attacks the other for a turn. Any objections?
                THANKS: A pleasure doing business, {you}.
                REFUSED: Understood, {you}. Unwise, but understood.
                """);
    }

    private Lines() {
    }

    private static void voice(final String name, final String text) {
        final Map<When, List<String>> lines = new EnumMap<>(When.class);
        for (final String row : text.split("\n")) {
            final int colon = row.indexOf(':');
            if (colon > 0) {
                final List<String> choices = new ArrayList<>();
                for (final String line : row.substring(colon + 1).split("\\|")) {
                    choices.add(line.trim());
                }
                lines.put(When.valueOf(row.substring(0, colon).trim()), choices);
            }
        }
        VOICES.put(name, lines);
    }

    static Iterable<String> voices() {
        return VOICES.keySet();
    }

    static List<String> all(final String voice, final When when) {
        final Map<When, List<String>> lines = VOICES.getOrDefault(voice, VOICES.get(PLAIN));
        return lines.containsKey(when) ? lines.get(when) : VOICES.get(PLAIN).get(when);
    }

    static String pick(final String voice, final When when, final Random random) {
        final List<String> choices = all(voice, when);
        return choices.get(random.nextInt(choices.size()));
    }
}
