package forge.screens.nights;

import java.util.ArrayList;
import java.util.List;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkin;
import forge.assets.FSkinFont;
import forge.card.CardRenderer;
import forge.card.CardRenderer.CardStackPosition;
import forge.card.CardZoom;
import forge.gamemodes.nights.Season;
import forge.item.PaperCard;
import forge.toolbox.FButton;
import forge.toolbox.FContainer;
import forge.toolbox.FDisplayObject;
import forge.util.Utils;

/** What the pages of Commander Nights are put together from. Every piece knows how high it is at a given width. */
final class NightsPieces {
    static final Color LAMP = color(236, 178, 92);
    static final Color INK = color(240, 233, 221);
    static final Color FADED = color(184, 173, 158);
    static final Color FELT = color(24, 38, 34);
    static final Color WOOD = color(46, 33, 27);
    static final Color NIGHT = color(17, 16, 22);
    static final Color EDGE = color(70, 68, 74);
    static final float GAP = Utils.scale(8);
    static final float CARD_RATIO = 88 / 63f;

    private NightsPieces() {
    }

    private static Color color(final int r, final int g, final int b) {
        return new Color(r / 255f, g / 255f, b / 255f, 1);
    }

    /** Something with a height that depends on the width. */
    abstract static class Piece extends FContainer {
        abstract float heightAt(float width);

        @Override
        protected void doLayout(final float width, final float height) {
        }
    }

    static final class Text extends Piece {
        private final String text;
        private final FSkinFont font;
        private final Color color;
        private final int align;

        Text(final String text, final int size, final Color color) {
            this(text, size, color, Align.left);
        }

        Text(final String text, final int size, final Color color, final int align) {
            this.text = text;
            this.font = FSkinFont.get(size);
            this.color = color;
            this.align = align;
        }

        @Override
        float heightAt(final float width) {
            return font.getWrappedBounds(text, width).height + font.getCapHeight() * 0.6f;
        }

        @Override
        public void draw(final Graphics g) {
            g.drawText(text, font, color, 0, 0, getWidth(), getHeight(), true, align, true);
        }
    }

    /** A button as wide as it is allowed to be. */
    static final class Press extends Piece {
        private final FButton button;
        private final float height;

        Press(final String label, final boolean big, final Runnable action) {
            button = add(new FButton(label, e -> action.run()));
            button.setFont(FSkinFont.get(big ? 14 : 12));
            height = Utils.AVG_FINGER_HEIGHT * (big ? 1f : 0.8f);
        }

        @Override
        float heightAt(final float width) {
            return height;
        }

        @Override
        protected void doLayout(final float width, final float h) {
            button.setBounds(0, 0, width, h);
        }
    }

    /** Any control of the app at the height of a finger. */
    static final class Control extends Piece {
        private final FDisplayObject control;

        Control(final FDisplayObject control) {
            this.control = add(control);
        }

        @Override
        float heightAt(final float width) {
            return Utils.AVG_FINGER_HEIGHT * 0.8f;
        }

        @Override
        protected void doLayout(final float width, final float h) {
            control.setBounds(0, 0, width, h);
        }
    }

    static void portrait(final Graphics g, final Season.Member m, final float x, final float y, final float size, final Color behind, final Color ring) {
        TextureRegion image = FSkin.getAvatars().get(m.avatar);
        image = image == null ? FSkin.getAvatars().get(0) : image;
        if (image != null) {
            g.drawImage(image, x, y, size, size);
            g.fillMaskedCorners(behind, x, y, size, size, size / 2, size / 2);
        }
        g.drawCircle(Utils.scale(ring == null ? 1 : 2), ring == null ? EDGE : ring, x + size / 2, y + size / 2, size / 2 - 1);
    }

    /** A portrait with a name, the commander under it and maybe a number at the end. */
    static final class Person extends Piece {
        private static final float SIZE = Utils.scale(38);
        private final Season.Member member;
        private final String number;
        private final Color behind;
        private final Color ring;

        Person(final Season.Member member, final String number, final Color behind, final Color ring) {
            this.member = member;
            this.number = number;
            this.behind = behind;
            this.ring = ring;
        }

        @Override
        float heightAt(final float width) {
            return SIZE + Utils.scale(4);
        }

        @Override
        public void draw(final Graphics g) {
            portrait(g, member, 0, Utils.scale(2), SIZE, behind, ring);
            final float x = SIZE + GAP;
            final float end = number == null ? 0 : Utils.scale(44);
            final float half = getHeight() / 2;
            g.drawText(member.name + (member.reigning ? "  (champion)" : ""), FSkinFont.get(13), INK, x, 0, getWidth() - x - end, half, false,
                    Align.left, true);
            g.drawText(member.commander, FSkinFont.get(10), FADED, x, half * 0.95f, getWidth() - x - end, half, false, Align.left, true);
            if (number != null) {
                g.drawText(number, FSkinFont.get(16), ring == null ? INK : ring, getWidth() - end, 0, end, getHeight(), false, Align.right, true);
            }
        }
    }

    static final class BigPortrait extends Piece {
        private final Season.Member member;

        BigPortrait(final Season.Member member) {
            this.member = member;
        }

        @Override
        float heightAt(final float width) {
            return Utils.scale(110);
        }

        @Override
        public void draw(final Graphics g) {
            portrait(g, member, (getWidth() - getHeight()) / 2, 0, getHeight(), WOOD, LAMP);
        }
    }

    /** A thin line. */
    static final class Line extends Piece {
        @Override
        float heightAt(final float width) {
            return Utils.scale(1);
        }

        @Override
        public void draw(final Graphics g) {
            g.fillRect(EDGE, 0, 0, getWidth(), getHeight());
        }
    }

    /** A card; a tap shows it at full size. */
    static final class CardImage extends Piece {
        private final PaperCard card;

        CardImage(final PaperCard card) {
            this.card = card;
        }

        @Override
        float heightAt(final float width) {
            return width * CARD_RATIO;
        }

        @Override
        public boolean tap(final float x, final float y, final int count) {
            CardZoom.show(card);
            return true;
        }

        @Override
        public boolean longPress(final float x, final float y) {
            CardZoom.show(card);
            return true;
        }

        @Override
        public void draw(final Graphics g) {
            CardRenderer.drawCard(g, card, 0, 0, getWidth(), getHeight(), CardStackPosition.Top);
        }
    }

    /** Pieces below each other, on a coloured board or on nothing. */
    static class Stack extends Piece {
        final List<Piece> pieces = new ArrayList<>();
        private final Color base;
        private final Color edge;
        private final float inset;
        private final float gap;

        Stack(final Color base, final Color edge) {
            this(base, edge, base == null ? 0 : Utils.scale(10), base == null ? GAP * 1.5f : Utils.scale(5));
        }

        private Stack(final Color base, final Color edge, final float inset, final float gap) {
            this.base = base;
            this.edge = edge;
            this.inset = inset;
            this.gap = gap;
        }

        static Stack plain() {
            return new Stack(null, null);
        }

        /** Without a board and with little room between the pieces. */
        static Stack tight() {
            return new Stack(null, null, 0, Utils.scale(4));
        }

        <T extends Piece> T put(final T piece) {
            pieces.add(piece);
            return add(piece);
        }

        @Override
        float heightAt(final float width) {
            float h = 2 * inset;
            for (final Piece p : pieces) {
                h += p.heightAt(width - 2 * inset) + gap;
            }
            return pieces.isEmpty() ? h : h - gap;
        }

        /** What is left over when the board is higher than its content goes above the last piece, so buttons in a row line up. */
        @Override
        protected void doLayout(final float width, final float height) {
            final float w = width - 2 * inset;
            float y = inset;
            for (int i = 0; i < pieces.size(); i++) {
                final Piece p = pieces.get(i);
                final float h = p.heightAt(w);
                if (i == pieces.size() - 1 && p instanceof Press) {
                    y = Math.max(y, height - inset - h);
                }
                p.setBounds(inset, y, w, h);
                y += h + gap;
            }
        }

        @Override
        protected void drawBackground(final Graphics g) {
            if (base != null) {
                final float r = Utils.scale(8);
                final float line = edge == null ? 0 : Utils.scale(1);
                if (edge != null) { // a board on a slightly larger one: an outline alone shows its corner pieces
                    g.fillRoundRect(edge, 0, 0, getWidth(), getHeight(), r);
                }
                g.fillRoundRect(base, line, line, getWidth() - 2 * line, getHeight() - 2 * line, r - line);
            }
        }
    }

    /** Pieces next to each other, in columns of the given shares. */
    static final class Columns extends Piece {
        private final List<Piece> pieces;
        private final float[] shares;
        private final boolean sameHeight;

        Columns(final List<? extends Piece> pieces, final boolean sameHeight, final float... shares) {
            this.pieces = new ArrayList<>(pieces);
            this.shares = shares;
            this.sameHeight = sameHeight;
            pieces.forEach(this::add);
        }

        private float widthOf(final int i, final float width) {
            float all = 0;
            for (int k = 0; k < pieces.size(); k++) {
                all += share(k);
            }
            return (width - GAP * (pieces.size() - 1)) * share(i) / all;
        }

        private float share(final int i) {
            return shares.length == 0 ? 1 : shares[Math.min(i, shares.length - 1)];
        }

        @Override
        float heightAt(final float width) {
            float h = 0;
            for (int i = 0; i < pieces.size(); i++) {
                h = Math.max(h, pieces.get(i).heightAt(widthOf(i, width)));
            }
            return h;
        }

        @Override
        protected void doLayout(final float width, final float height) {
            float x = 0;
            for (int i = 0; i < pieces.size(); i++) {
                final float w = widthOf(i, width);
                pieces.get(i).setBounds(x, 0, w, sameHeight ? height : pieces.get(i).heightAt(w));
                x += w + GAP;
            }
        }
    }
}
