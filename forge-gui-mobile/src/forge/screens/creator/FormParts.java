package forge.screens.creator;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinColor;
import forge.assets.FSkinColor.Colors;
import forge.assets.FSkinFont;
import forge.toolbox.FCheckBox;
import forge.toolbox.FComboBox;
import forge.toolbox.FContainer;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FLabel;
import forge.toolbox.FOptionPane;
import forge.toolbox.FScrollPane;
import forge.toolbox.FTextArea;
import forge.toolbox.FTextField;
import forge.toolbox.Frost;
import forge.util.Utils;

/** The small pieces the card creator's form is built from. Each writes straight into the design as it changes. */
final class FormParts {
    static final FSkinFont FONT = FSkinFont.get(11);
    private static final FSkinFont CHECK_FONT = FSkinFont.get(10);
    static final float GAP = Utils.scale(5);
    static final float ROW_HEIGHT = Math.round(Utils.AVG_FINGER_HEIGHT * 0.66f);
    private static final float CHECK_HEIGHT = Math.round(Utils.AVG_FINGER_HEIGHT * 0.52f);

    /** The height of a card for each bit of its width. */
    static final float CARD_SHAPE = 504f / 360f;

    private FormParts() { }

    /** Part of a box, as tall as it needs to be for the width it gets. */
    abstract static class Row extends FContainer {
        /** Puts everything in its place, and gives back the height that takes. */
        abstract float layOut(float width);

        @Override
        protected void doLayout(final float width, final float height) {
            layOut(width);
        }
    }

    /** Things next to each other, going on to the next line when there is no more room. */
    static final class Flow extends Row {
        private record Item(FDisplayObject object, float width, boolean grows) { }
        private final List<Item> items = new ArrayList<>();
        private float rowHeight = ROW_HEIGHT;
        private boolean columns;

        <T extends FDisplayObject> T add(final T object, final float width) {
            return add(object, width, false);
        }

        /** One that grows takes up what is left of its line. */
        <T extends FDisplayObject> T add(final T object, final float width, final boolean grows) {
            items.add(new Item(object, width, grows));
            return super.add(object);
        }

        /** Lines a lot of check boxes up in columns, at least two. */
        void columns() {
            columns = true;
            rowHeight = CHECK_HEIGHT;
        }

        @Override
        float layOut(final float width) {
            if (columns) {
                final float widest = (float) items.stream().mapToDouble(Item::width).max().orElse(0);
                final int across = Math.max(2, (int) ((width + GAP) / (widest + GAP)));
                final float each = (width + GAP) / across - GAP - 0.01f; // a little less, so rounding can't push one off the line
                items.replaceAll(i -> new Item(i.object, each, false));
            }
            float y = 0;
            int start = 0;
            while (start < items.size()) {
                float used = Math.min(width, items.get(start).width);
                int end = start + 1;
                while (end < items.size() && used + GAP + items.get(end).width <= width) {
                    used += GAP + items.get(end).width;
                    end++;
                }
                final long growing = items.subList(start, end).stream().filter(Item::grows).count();
                final float extra = growing == 0 ? 0 : (width - used) / growing;
                float x = 0;
                for (final Item i : items.subList(start, end)) {
                    final float w = Math.min(width, i.width) + (i.grows ? extra : 0);
                    i.object.setBounds(x, y, w, rowHeight);
                    x += w + GAP;
                }
                y += rowHeight + (rowHeight < ROW_HEIGHT ? GAP / 2 : GAP);
                start = end;
            }
            return Math.max(0, y - GAP);
        }
    }

    /** A card with things beside it. */
    static final class CardBeside extends Row {
        private final FDisplayObject card;
        private final Row beside;

        CardBeside(final FDisplayObject card, final Row beside) {
            this.card = add(card);
            this.beside = add(beside);
        }

        @Override
        float layOut(final float width) {
            final float cardWidth = Math.min(width * 0.38f, Utils.AVG_FINGER_HEIGHT * 4);
            final float cardHeight = cardWidth * CARD_SHAPE;
            card.setBounds(0, 0, cardWidth, cardHeight);
            final float w = width - cardWidth - GAP;
            final float h = beside.layOut(w);
            beside.setBounds(cardWidth + GAP, 0, w, h);
            return Math.max(cardHeight, h);
        }
    }

    /** A framed part of the form: rows from top to bottom. */
    static final class Box extends Row {
        private final List<FDisplayObject> rows = new ArrayList<>();

        @Override
        public <T extends FDisplayObject> T add(final T row) {
            rows.add(row);
            return super.add(row);
        }

        @Override
        float layOut(final float width) {
            final float w = width - 2 * GAP;
            float y = GAP;
            for (final FDisplayObject row : rows) {
                final float h;
                if (row instanceof Row r) {
                    h = r.layOut(w);
                } else if (row instanceof FTextArea t) {
                    h = t.getPreferredHeight(w);
                } else {
                    h = ROW_HEIGHT * 0.8f;
                }
                row.setBounds(GAP, y, w, h);
                y += h + GAP;
            }
            return y;
        }

        @Override
        protected void drawBackground(final Graphics g) {
            if (Frost.isOn()) {
                g.fillRect(Frost.slate(0.55f), 0, 0, getWidth(), getHeight());
            } else {
                g.fillRect(FSkinColor.get(Colors.CLR_THEME2).alphaColor(0.6f), 0, 0, getWidth(), getHeight());
            }
            g.drawRect(Utils.scale(1), FSkinColor.get(Colors.CLR_BORDERS), 0, 0, getWidth(), getHeight());
        }
    }

    static float widthOf(final String s) {
        return FONT.getBounds(s).width;
    }

    static void text(final Flow to, final String s) {
        to.add(new FLabel.Builder().text(s).font(FONT).insets(new Vector2(0, 0)).build(), widthOf(s) + Utils.scale(2));
    }

    static FLabel heading(final String s) {
        return new FLabel.Builder().text(s).font(FSkinFont.get(14)).align(Align.left).build();
    }

    /** Words that aren't part of the form, such as what an ability says so far. */
    static FTextArea note(final String s) {
        final FTextArea t = new FTextArea(true, s);
        t.setFont(FONT);
        t.setTextColor(FLabel.getInlineLabelColor());
        return t;
    }

    static FLabel button(final String s, final Runnable onTap) {
        return new FLabel.ButtonBuilder().text(s).font(FONT).alphaComposite(1f).command(e -> onTap.run()).build();
    }

    static void button(final Flow to, final String s, final Runnable onTap) {
        to.add(button(s, onTap), Math.max(ROW_HEIGHT, widthOf(s) + 4 * GAP));
    }

    /** A button with one mana symbol on it. */
    static void symbol(final Flow to, final String symbol, final Runnable onTap) {
        to.add(button("{" + symbol + "}", onTap), ROW_HEIGHT * 1.05f);
    }

    /** A button that explains what to type. */
    static void help(final Flow to, final String title, final String explanation) {
        to.add(button("?", () -> FOptionPane.showMessageDialog(explanation, title)), ROW_HEIGHT * 0.8f);
    }

    static FTextField field(final Flow to, final String value, final String ghost, final float width, final boolean grows, final Consumer<String> onChange) {
        final FTextField f = new Field(value);
        f.setGhostText(ghost);
        f.setLiveChangeEvents(true);
        f.setChangedHandler(e -> onChange.accept(f.getText()));
        return to.add(f, Utils.scale(width), grows);
    }

    /** A box for a whole number. Anything else counts as 0, which the form then points out. */
    static void number(final Flow to, final int value, final IntConsumer onChange) {
        field(to, String.valueOf(value), "0", 45, false, s -> {
            final String t = s.trim().replaceFirst("^\\+", "");
            onChange.accept(t.matches("-?\\d{1,4}") ? Integer.parseInt(t) : 0);
        }).setAlignment(Align.center);
    }

    static void check(final Flow to, final String label, final boolean value, final Consumer<Boolean> onChange) {
        final FCheckBox c = new FCheckBox(label, value);
        c.setFont(CHECK_FONT);
        c.setCommand(e -> onChange.accept(c.isSelected()));
        to.add(c, CHECK_FONT.getBounds(label).width + CHECK_HEIGHT + 2 * GAP);
    }

    /** Something to pick from a list, as wide as what is picked now. */
    @SuppressWarnings("unchecked")
    static <T> void combo(final Flow to, final List<?> items, final T value, final Consumer<T> onChange) {
        final FComboBox<Object> c = new FComboBox<>() {
            @Override
            public boolean tap(final float x, final float y, final int count) {
                PickList.show(items, value, picked -> onChange.accept((T) picked));
                return true;
            }
        };
        c.setFont(FONT);
        c.setItems(new ArrayList<>(items), value);
        to.add(c, widthOf(String.valueOf(value)) + ROW_HEIGHT / 2 + 5 * GAP);
    }

    /** A text field that moves up out of the way of the on-screen keyboard. */
    private static final class Field extends FTextField {
        private Field(final String value) {
            super(value);
            setFont(FONT);
        }

        @Override
        public boolean startEdit() {
            final boolean started = super.startEdit();
            if (started) {
                CardDesignerScreen.showAboveKeyboard(this);
            }
            return started;
        }
    }

    /** The part of the form that scrolls: boxes from top to bottom, with room below to move the last ones above the keyboard. */
    static final class Form extends FScrollPane {
        private float extraRoom;

        /** While something is typed, everything can be scrolled up to the top. */
        void setExtraRoom(final float extraRoom0) {
            if (extraRoom != extraRoom0) {
                extraRoom = extraRoom0;
                revalidate();
            }
        }

        @Override
        protected ScrollBounds layoutAndGetScrollBounds(final float visibleWidth, final float visibleHeight) {
            float y = GAP;
            for (final FDisplayObject child : getChildren()) {
                final float w = visibleWidth - 2 * GAP;
                final float h = child instanceof Row r ? r.layOut(w) : child.getHeight();
                child.setBounds(GAP, y, w, h);
                y += h + GAP;
            }
            return new ScrollBounds(visibleWidth, y + extraRoom);
        }
    }
}
