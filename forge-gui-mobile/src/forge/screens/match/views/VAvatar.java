package forge.screens.match.views;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Align;

import forge.Forge;
import forge.Graphics;
import forge.animation.ForgeAnimation;
import forge.ai.politics.TableSigns;
import forge.assets.FImage;
import forge.assets.FSkinColor;
import forge.assets.FSkinFont;
import forge.game.card.CounterEnumType;
import forge.game.GameView;
import forge.game.player.PlayerView;
import forge.screens.match.MatchController;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FSelectionBox;
import forge.util.AITimeoutTracker;
import forge.util.ThreadUtil;
import forge.util.Utils;

import static forge.assets.FSkin.getDefaultSkinFile;

public class VAvatar extends FDisplayObject {
    public static final float WIDTH = Utils.AVG_FINGER_WIDTH;
    public static final float HEIGHT = Utils.AVG_FINGER_HEIGHT;

    private final PlayerView player;
    private final FImage image;
    private final AvatarAnimation avatarAnimation;
    private int lifeDifference;
    private static final FSkinFont LIFE_FONT = FSkinFont.get(18);
    private static final Color BAR_BG    = new Color(0f, 0f, 0f, 0.65f);
    private static final Color BAR_GREEN = Color.LIME;
    private static final Color BAR_AMBER = Color.ORANGE;
    private static final Color BAR_RED   = Color.RED;

    static {
        // wakes the renderer when the bar is due (needed if continuous rendering is off)
        AITimeoutTracker.setRepaintHook(() -> Gdx.graphics.requestRendering());
        TableSigns.setRepaintHook(() -> Gdx.graphics.requestRendering());
    }

    private static final Color FACE_INK = new Color(0.12f, 0.12f, 0.12f, 1f);
    private static final Color FACE_PEACE = new Color(0.27f, 0.63f, 1f, 1f);
    private static final Color FACE_ANGRY = new Color(0.92f, 0.27f, 0.24f, 1f);
    private static final Color FACE_ANNOYED = new Color(1f, 0.65f, 0.2f, 1f);
    private static final Color FACE_NEUTRAL = new Color(0.94f, 0.84f, 0.43f, 1f);
    private static final Color FACE_FRIENDLY = new Color(0.43f, 0.82f, 0.39f, 1f);

    /** How this player feels about the person holding the phone (see TablePolitics): a face in the corner, tap to talk. */
    private void drawMood(final Graphics g, final float w, final float h) {
        final GameView gv = MatchController.instance.getGameView();
        final TableSigns.Sign sign = gv == null || player.getHasLost() ? null : TableSigns.get(gv.getId(), player.getId());
        if (sign == null) return;
        final float size = Math.max(Utils.scale(9), Math.min(w, h) * 0.38f);
        final float r = size / 2;
        final float x = w - r - Utils.scale(1);
        final float y = r + Utils.scale(1);
        g.fillCircle(sign.peace() ? FACE_PEACE : FACE_INK, x, y, r);
        g.fillCircle(switch (sign.mood()) {
            case ANGRY -> FACE_ANGRY;
            case ANNOYED -> FACE_ANNOYED;
            case NEUTRAL -> FACE_NEUTRAL;
            case FRIENDLY -> FACE_FRIENDLY;
        }, x, y, r - Math.max(Utils.scale(0.8f), size / 9));
        g.fillCircle(FACE_INK, x - size * 0.16f, y - size * 0.08f, size * 0.06f);
        g.fillCircle(FACE_INK, x + size * 0.16f, y - size * 0.08f, size * 0.06f);
        // the middle of the mouth against its corners: below them it smiles
        final float curve = switch (sign.mood()) {
            case ANGRY, ANNOYED -> -0.09f;
            case NEUTRAL -> 0f;
            case FRIENDLY -> 0.09f;
        } * size;
        final float line = Math.max(1f, size * 0.07f);
        final float corner = y + size * 0.17f - curve / 2;
        g.drawLine(line, FACE_INK, x - size * 0.18f, corner, x - size * 0.07f, corner + curve);
        g.drawLine(line, FACE_INK, x - size * 0.07f, corner + curve, x + size * 0.07f, corner + curve);
        g.drawLine(line, FACE_INK, x + size * 0.07f, corner + curve, x + size * 0.18f, corner);

        if (sign.deed().isEmpty()) return;
        // they did something you have not answered yet: a red mark in the other corner
        final float mx = r + Utils.scale(1);
        g.fillCircle(FACE_INK, mx, y, r);
        g.fillCircle(Color.WHITE, mx, y, r - Math.max(Utils.scale(0.6f), size / 12));
        final float bar = Math.max(Utils.scale(1), size * 0.17f);
        g.fillRect(FACE_ANGRY, mx - bar / 2, y - size * 0.3f, bar, size * 0.36f);
        g.fillCircle(FACE_ANGRY, mx, y + size * 0.23f, bar * 0.6f);
    }

    private void drawAITimeoutBar(Graphics g, float w, float h) {
        final GameView gv = MatchController.instance.getGameView();
        if (gv == null) return;
        final float f = AITimeoutTracker.getRemainingFraction(AITimeoutTracker.key(gv.getId(), player.getId()));
        if (f < 0f) return;                                   // hidden: <2s, finished, or timed out
        final float barH = Math.max(Utils.scale(3), h / 10f);
        final float y = h - barH;
        g.fillRect(BAR_BG, 0, y, w, barH);
        g.fillRect(f > 0.5f ? BAR_GREEN : f > 0.25f ? BAR_AMBER : BAR_RED, 0, y, w * f, barH);
        Gdx.graphics.requestRendering();                      // keep animating while visible
    }

    public VAvatar(PlayerView player0) {
        player = player0;
        image = MatchController.getPlayerAvatar(player);
        setSize(WIDTH, HEIGHT);
        avatarAnimation = new AvatarAnimation();
    }

    public VAvatar(PlayerView player0, float size) {
        player = player0;
        image = MatchController.getPlayerAvatar(player);
        setSize(size, size);
        avatarAnimation = new AvatarAnimation();
    }

    public void addLifeDifference(int delta) {
        lifeDifference += delta;
    }
    private class AvatarAnimation extends ForgeAnimation {
        private static final float DURATION = 1.2f;
        private float progress = 0;
        Texture splatter = Forge.getAssets().getTexture(getDefaultSkinFile("splatter.png"));

        private void drawAvatar(Graphics g, FImage image, float x, float y, float w, float h) {
            float percentage = progress / DURATION;
            if (percentage < 0) {
                percentage = 0;
            } else if (percentage > 1) {
                percentage = 1;
            }
            float mod = w/2f;
            int amount = lifeDifference;
            float oldAlpha = g.getfloatAlphaComposite();
            float fade = 1-(percentage*1);
            if (amount > 0) {
                g.drawAvatarImage(image, x, y, w, h, player.getHasLost(), 0);
                drawPlayerIndicator(g, w, h, percentage);
                g.setAlphaComposite(fade);
                g.drawRect(w / 12f, Color.WHITE, 0, 0, w, h);
                g.drawOutlinedText("+"+amount, LIFE_FONT,Color.WHITE, Color.SKY, 0, (getHeight()/2)*fade, getWidth(), getHeight(), false, Align.center, true);
                g.setAlphaComposite(oldAlpha);
            } else if (amount < 0) {
                if (splatter == null) {
                    g.setColorRGBA(1, percentage, percentage, oldAlpha);
                    g.drawAvatarImage(image, x, y, w, h, player.getHasLost(), 0);
                    g.resetColorRGBA(oldAlpha);
                } else {
                    g.drawAvatarImage(image, x, y, w, h, player.getHasLost(), 0);
                    g.setAlphaComposite(fade);
                    g.drawImage(splatter, x-mod/2, y-mod/2, w+mod, h+mod);
                    g.setAlphaComposite(oldAlpha);
                }
                drawPlayerIndicator(g, w, h, percentage);
                g.setAlphaComposite(fade);
                g.drawOutlinedText(String.valueOf(amount), LIFE_FONT,Color.RED, Color.ORANGE, 0, (getHeight()/2)*fade, getWidth(), getHeight(), false, Align.center, true);
                g.setAlphaComposite(oldAlpha);
            }
        }

        @Override
        protected boolean advance(float dt) {
            progress += dt;
            return progress < DURATION;
        }

        @Override
        protected void onEnd(boolean endingAll) {
            progress = 0;
            lifeDifference = 0;
        }
    }

    @Override
    public boolean tap(float x, float y, int count) {
        //must invoke in game thread in case a dialog needs to be shown
        ThreadUtil.invokeInGameThread(() -> MatchController.instance.getGameController().selectPlayer(player, null));
        return true;
    }

    @Override
    public boolean longPress(float x, float y) {
        //must invoke in game thread in case a dialog needs to be shown
        ThreadUtil.invokeInGameThread(() -> MatchController.instance.showFullControl(player, x, y));
        return true;
    }

    public Vector2 getTargetingArrowOrigin() {
        return getTargetingArrowOrigin(false);
    }

    public Vector2 getTargetingArrowOrigin(boolean panelOnRight) {
        if (!isVisible() || getWidth() <= 0f || getHeight() <= 0f) { return null; }
        Vector2 origin = new Vector2(this.screenPos.x, this.screenPos.y);
        //Use the edge facing the battlefield, not the outer edge beside the player's labels.
        origin.x += panelOnRight ? getWidth() / 8f : getWidth() - getWidth() / 8f;
        origin.y += getHeight() - getHeight() / 8f;
        return origin;
    }

    @Override
    public void draw(Graphics g) {
        float w = isHovered() ? getWidth()/16f+getWidth() : getWidth();
        float h = isHovered() ? getWidth()/16f+getHeight() : getHeight();

        if (avatarAnimation != null && MatchController.instance.getGameView() != null && !MatchController.instance.getGameView().isMatchOver()) {
            if (lifeDifference != 0) {
                avatarAnimation.start();
                avatarAnimation.drawAvatar(g, image, 0, 0, w, h);
            } else {
                g.drawAvatarImage(image, 0, 0, w, h, player.getHasLost(), 0);
                drawPlayerIndicator(g, w, h, 1);
            }
        } else {
            g.drawAvatarImage(image, 0, 0, w, h, player.getHasLost(), 0);
        }

        drawAITimeoutBar(g, w, h);
        drawMood(g, w, h);
        if (Forge.altPlayerLayout && Forge.isLandscapeMode())
            return;

        //display XP in lower right corner of avatar
        int xp = player.getCounters(CounterEnumType.EXPERIENCE);
        if (xp > 0) {
            //use font and padding from phase indicator so text lines up
            FSkinFont font = VPhaseIndicator.BASE_FONT;
            float xpHeight = font.getCapHeight();
            g.drawOutlinedText(xp + " XP", font, Color.WHITE, Color.BLACK, 0, h - xpHeight - VPhaseIndicator.PADDING_Y, w - VPhaseIndicator.PADDING_X, h, false, Align.right, false);
        }
    }
    private void drawPlayerIndicator(Graphics g, float w, float h, float alphaModifier) {
        float oldAlpha = g.getfloatAlphaComposite();
        boolean displayPriority = true;
        for (PlayerView playerView : MatchController.instance.getGameView().getPlayers()) {
            if (playerView.isAI()) {
                //only display priority indicator if there's no AI player
                displayPriority = false;
                break;
            }
        }
        //turn indicator
        if (player.sharesTeamWith(MatchController.instance.getGameView().getPlayerTurn())) {
            float alpha = displayPriority ? 1f : 0.8f;
            if (alphaModifier < 1)
                alpha = alphaModifier;
            g.drawRect(ringWidth(w), FSkinColor.getStandardColor(Color.CYAN).alphaColor(alpha), 0, 0, w, h);
        }
        //priority indicator
        if (displayPriority && player.getHasPriority() && alphaModifier == 1) {
            g.drawRect(ringWidth(w), FSkinColor.getStandardColor(Color.LIME).alphaColor(0.6f), 0, 0, w, h);
        }
        //highlighted (chosen) or valid to choose
        if (MatchController.instance.isHighlighted(player)) {
            FSelectionBox.drawChosen(g, w / 16f, 0, 0, w, h);
        } else if (MatchController.instance.isSelectable(player)) {
            FSelectionBox.draw(g, Math.max(Utils.scale(2), w / 20f), 0, 0, w, h);
        }
        //selector
        if (Forge.hasGamepad()) {
            if (MatchController.getView().selectedPlayerPanel() != null) {
                if (MatchController.getView().selectedPlayerPanel().getPlayer() == player) {
                    FSelectionBox.draw(g, Color.ORANGE, w / 16f, 0, 0, w, h);
                }
            }
        }
    }

    //compact layout: a thin ring, so it does not swallow a small avatar
    private static float ringWidth(float w) {
        return VPlayerPanel.isCompactLayout() ? Math.max(Utils.scale(1.5f), w / 32f) : w / 16f;
    }

    @Override
    public boolean keyDown(int keyCode) {
        if (keyCode == Input.Keys.PAGE_DOWN) { // left analog down to select current selected panel
            //must invoke in game thread in case a dialog needs to be shown
            if (MatchController.getView().selectedPlayerPanel() != null) {
                PlayerView selected = MatchController.getView().selectedPlayerPanel().getPlayer();
                if (selected != null)
                    ThreadUtil.invokeInGameThread(() -> MatchController.instance.getGameController().selectPlayer(selected, null));
            }
            return true;
        }
        return super.keyDown(keyCode);
    }
}
