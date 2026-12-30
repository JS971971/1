package forge.screens.creator;

import java.util.List;
import java.util.function.Consumer;

import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinColor;
import forge.assets.FSkinColor.Colors;
import forge.assets.FSkinFont;
import forge.gui.util.ListHeading;
import forge.toolbox.FChoiceList;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FLabel;
import forge.toolbox.FOverlay;
import forge.toolbox.FScrollPane;
import forge.toolbox.Frost;
import forge.util.Utils;

/** A list over the whole width of the screen, where one tap picks something. */
final class PickList extends FOverlay {
    private static final float ROW_HEIGHT = Math.round(Utils.AVG_FINGER_HEIGHT * 0.75f);
    private static final FSkinFont FONT = FSkinFont.get(13);

    private final Rows rows = add(new Rows());
    private final Object current;
    private final Consumer<Object> onPick;
    private Row currentRow;

    private PickList(final List<?> items, final Object current, final Consumer<Object> onPick) {
        this.current = current;
        this.onPick = onPick;
        for (final Object item : items) {
            final Row row = rows.add(new Row(item));
            if (item == current) {
                currentRow = row;
            }
        }
    }

    static void show(final List<?> items, final Object current, final Consumer<Object> onPick) {
        new PickList(items, current, onPick).show();
    }

    @Override
    protected void doLayout(final float width, final float height) {
        final float margin = ROW_HEIGHT / 3;
        final float w = Math.min(width - 2 * margin, ROW_HEIGHT * 10);
        final float h = Math.min(height - 4 * margin, rows.getChildCount() * ROW_HEIGHT);
        rows.setBounds((width - w) / 2, (height - h) / 2, w, h);
        if (currentRow != null) {
            rows.scrollIntoView(currentRow, h / 3);
        }
    }

    /** A tap next to the list closes it. */
    @Override
    public boolean tap(final float x, final float y, final int count) {
        hide();
        return true;
    }

    private static final class Rows extends FScrollPane {
        @Override
        protected ScrollBounds layoutAndGetScrollBounds(final float visibleWidth, final float visibleHeight) {
            float y = 0;
            for (final FDisplayObject row : getChildren()) {
                row.setBounds(0, y, visibleWidth, ROW_HEIGHT);
                y += ROW_HEIGHT;
            }
            return new ScrollBounds(visibleWidth, y);
        }

        @Override
        protected void drawBackground(final Graphics g) {
            if (Frost.isOn()) {
                g.fillRect(Frost.slate(1f), 0, 0, getWidth(), getHeight());
            } else {
                g.fillRect(FSkinColor.get(Colors.CLR_THEME2), 0, 0, getWidth(), getHeight());
            }
        }

        @Override
        protected void drawOverlay(final Graphics g) {
            if (getMaxScrollTop() > 0) { // how far down the list this is
                final float h = getHeight() * getHeight() / getScrollHeight();
                final float w = Utils.scale(3);
                g.fillRect(getIndicatorColor(), getWidth() - w, (getHeight() - h) * getScrollTop() / getMaxScrollTop(), w, h);
            }
            g.drawRect(Utils.scale(1), FSkinColor.get(Colors.CLR_BORDERS), 0, 0, getWidth(), getHeight());
        }
    }

    private final class Row extends FDisplayObject {
        private final Object item;

        private Row(final Object item) {
            this.item = item;
        }

        @Override
        public boolean tap(final float x, final float y, final int count) {
            if (!(item instanceof ListHeading)) {
                hide();
                if (item != current) {
                    onPick.accept(item);
                }
            }
            return true;
        }

        @Override
        public void draw(final Graphics g) {
            final float pad = Utils.scale(8);
            final float w = getWidth() - 2 * pad;
            if (item instanceof ListHeading) {
                g.drawText(item.toString().toUpperCase(), FSkinFont.get(10), FLabel.getInlineLabelColor(), pad, getHeight() * 0.3f, w, getHeight() * 0.7f, false, Align.left, true);
                return;
            }
            if (item == current) {
                g.fillRect(FChoiceList.getSelColor(), 0, 0, getWidth(), getHeight());
            }
            g.drawText(item.toString(), FONT, FLabel.getDefaultTextColor(), pad, 0, w, getHeight(), false, Align.left, true);
        }
    }
}
