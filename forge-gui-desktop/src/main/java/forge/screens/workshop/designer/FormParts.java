package forge.screens.workshop.designer;

import java.awt.Component;
import java.awt.event.ItemEvent;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

import forge.localinstance.skin.FSkinProp;
import forge.toolbox.FCheckBox;
import forge.toolbox.FComboBox;
import forge.toolbox.FLabel;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinnedPanel;
import forge.toolbox.FTextField;
import net.miginfocom.swing.MigLayout;

/** The small pieces the card creator's form is built from. Each writes straight into the design as it changes. */
final class FormParts {
    private FormParts() { }

    static JPanel row() {
        final JPanel p = new JPanel(new MigLayout("insets 0, gap 5 3, hidemode 3"));
        p.setOpaque(false);
        return p;
    }

    /** A row that breaks onto the next line when the form is narrow. */
    static JPanel flow() {
        final JPanel p = new JPanel(new WrapLayout(5, 3));
        p.setOpaque(false);
        return p;
    }

    static SkinnedPanel box() {
        final SkinnedPanel p = new SkinnedPanel(new MigLayout("insets 6 8 8 8, gap 5 4, wrap, hidemode 3", "[grow, fill]"));
        p.setBackground(FSkin.getColor(FSkin.Colors.CLR_THEME2));
        p.setBorder(new FSkin.LineSkinBorder(FSkin.getColor(FSkin.Colors.CLR_BORDERS)));
        return p;
    }

    static FLabel text(final String s) {
        return new FLabel.Builder().text(s).fontSize(13).fontAlign(SwingConstants.LEFT).build();
    }

    static FLabel heading(final String s) {
        return new FLabel.Builder().text(s).fontSize(15).fontStyle(java.awt.Font.BOLD).fontAlign(SwingConstants.LEFT).build();
    }

    static FLabel button(final String s, final String tooltip, final Runnable onClick) {
        final FLabel b = new FLabel.ButtonBuilder().text(s).tooltip(tooltip).fontSize(13).build();
        b.setCommand(onClick);
        return b;
    }

    static FLabel iconButton(final FSkinProp icon, final String tooltip, final Runnable onClick) {
        final FLabel b = new FLabel.ButtonBuilder().tooltip(tooltip).icon(FSkin.getIcon(icon)).iconScaleFactor(0.9).build();
        b.setCommand(onClick);
        return b;
    }

    static FTextField field(final String value, final String ghost, final String tooltip, final Consumer<String> onChange) {
        final FTextField f = new FTextField.Builder().text(value).ghostText(ghost).showGhostTextWithFocus().build();
        f.setGhostTextFaint(true);
        if (tooltip != null) {
            f.setToolTipText(tooltip);
        }
        f.addChangeListener(new FTextField.ChangeListener() {
            @Override
            public void textChanged() {
                onChange.accept(f.getText());
            }
        });
        return f;
    }

    /** A box for a whole number. Anything else counts as 0, which the form then points out. */
    static FTextField number(final int value, final String tooltip, final IntConsumer onChange) {
        return field(String.valueOf(value), "0", tooltip, s -> {
            final String t = s.trim().replaceFirst("^\\+", "");
            onChange.accept(t.matches("-?\\d{1,4}") ? Integer.parseInt(t) : 0);
        });
    }

    static FCheckBox check(final String label, final boolean value, final String tooltip, final Consumer<Boolean> onChange) {
        final FCheckBox c = new FCheckBox(label, value);
        c.setFont(FSkin.getFont(13));
        if (tooltip != null) {
            c.setToolTipText(tooltip);
        }
        c.addActionListener(e -> onChange.accept(c.isSelected()));
        return c;
    }

    static <T> FComboBox<T> combo(final List<T> items, final T value, final Consumer<T> onChange) {
        final FComboBox<T> c = new FComboBox<>(items);
        c.setSelectedItem(value);
        c.setSkinFont(FSkin.getFont(13));
        c.setMaximumRowCount(18);
        c.addItemListener(e -> {
            if (e.getStateChange() == ItemEvent.SELECTED) {
                onChange.accept(c.getSelectedItem());
            }
        });
        return c;
    }

    /** Shows each choice as its label, but with a heading before the first of a group. */
    static <T> void groupHeadings(final FComboBox<T> combo, final java.util.function.Function<T, String> headingBefore) {
        final javax.swing.ListCellRenderer<? super T> plain = combo.getRenderer();
        combo.setRenderer((list, value, index, selected, focused) -> {
            final Component c = plain.getListCellRendererComponent(list, value, index, selected, focused);
            final String heading = index < 0 || value == null ? null : headingBefore.apply(value);
            if (heading == null) {
                return c;
            }
            final JPanel both = new JPanel(new java.awt.BorderLayout());
            both.setOpaque(false);
            final Component h = new DefaultListCellRenderer().getListCellRendererComponent((JList<?>) list, heading, index, false, false);
            h.setFont(c.getFont().deriveFont(java.awt.Font.BOLD));
            h.setForeground(FSkin.getColor(FSkin.Colors.CLR_INACTIVE).brighter().getColor());
            h.setBackground(list.getBackground());
            both.add(h, java.awt.BorderLayout.NORTH);
            both.add(c, java.awt.BorderLayout.CENTER);
            return both;
        });
    }

    static void width(final JComponent c, final int w) {
        final java.awt.Dimension d = new java.awt.Dimension(w, FTextField.HEIGHT);
        c.setPreferredSize(d);
        c.setMinimumSize(d);
    }

    /** Gives something a width, or as much as its words need if that is more. */
    static <T extends JComponent> T sized(final T c, final int w) {
        width(c, Math.max(w, c instanceof FLabel l ? l.getAutoSizeWidth() + 12 : c instanceof FCheckBox b ? b.getPreferredSize().width + 4
            : c instanceof FComboBox<?> b ? Math.min(360, b.getPreferredSize().width) : 0));
        return c;
    }
}
