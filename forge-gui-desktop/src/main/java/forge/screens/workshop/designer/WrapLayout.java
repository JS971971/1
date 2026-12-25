package forge.screens.workshop.designer;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;

/** Lays things out in a line, left to right, and starts a new line when they no longer fit the width they are given. */
final class WrapLayout implements LayoutManager {
    private final int hgap;
    private final int vgap;

    WrapLayout(final int hgap, final int vgap) {
        this.hgap = hgap;
        this.vgap = vgap;
    }

    private Dimension lay(final Container parent, final boolean apply) {
        final Insets in = parent.getInsets();
        final int width = parent.getWidth() > 0 ? parent.getWidth() : widthAbove(parent);
        final int right = width <= 0 ? Integer.MAX_VALUE : width - in.right;
        int x = in.left;
        int y = in.top;
        int lineHeight = 0;
        int widest = 0;
        int lineStart = 0;
        for (int i = 0; i < parent.getComponentCount(); i++) {
            final Component c = parent.getComponent(i);
            if (!c.isVisible()) {
                continue;
            }
            final Dimension d = c.getPreferredSize();
            final int w = Math.min(d.width, right - in.left);
            if (x > in.left && x + w > right) {
                if (apply) {
                    centre(parent, lineStart, i, y, lineHeight);
                }
                x = in.left;
                y += lineHeight + vgap;
                lineHeight = 0;
                lineStart = i;
            }
            if (apply) {
                c.setBounds(x, y, w, d.height);
            }
            x += w + hgap;
            widest = Math.max(widest, x - hgap);
            lineHeight = Math.max(lineHeight, d.height);
        }
        if (apply) {
            centre(parent, lineStart, parent.getComponentCount(), y, lineHeight);
        }
        return new Dimension(widest + in.right, y + lineHeight + in.bottom);
    }

    private static void centre(final Container parent, final int from, final int to, final int y, final int height) {
        for (int i = from; i < to; i++) {
            final Component c = parent.getComponent(i);
            c.setLocation(c.getX(), y + (height - c.getHeight()) / 2);
        }
    }

    /** Before the first layout the panel has no width yet, so the nearest parent's is the best guess. */
    private static int widthAbove(final Container parent) {
        for (Container p = parent.getParent(); p != null; p = p.getParent()) {
            if (p.getWidth() > 0) {
                return p.getWidth() - 40;
            }
        }
        return 0;
    }

    @Override
    public Dimension preferredLayoutSize(final Container parent) {
        return lay(parent, false);
    }

    @Override
    public Dimension minimumLayoutSize(final Container parent) {
        return new Dimension(60, lay(parent, false).height);
    }

    @Override
    public void layoutContainer(final Container parent) {
        lay(parent, true);
    }

    @Override
    public void addLayoutComponent(final String name, final Component comp) { }

    @Override
    public void removeLayoutComponent(final Component comp) { }
}
