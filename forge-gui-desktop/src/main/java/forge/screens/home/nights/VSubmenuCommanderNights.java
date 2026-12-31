package forge.screens.home.nights;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.ScrollPaneConstants;

import forge.ai.politics.TableMemory;
import forge.deck.Deck;
import forge.gamemodes.nights.CommanderNights;
import forge.gamemodes.nights.NightGoal;
import forge.gamemodes.nights.RuleZero;
import forge.gamemodes.nights.Season;
import forge.gui.CardPicturePanel;
import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.screens.home.EMenuGroup;
import forge.screens.home.IVSubmenu;
import forge.screens.home.VHomeUI;
import forge.toolbox.FButton;
import forge.toolbox.FComboBox;
import forge.toolbox.FRadioButton;
import forge.toolbox.FScrollPanel;
import forge.toolbox.FSkin;
import net.miginfocom.swing.MigLayout;

/** The page of Commander Nights: the talk before a season, the tables of a night, what there is to win, and who stands where. */
public enum VSubmenuCommanderNights implements IVSubmenu<CSubmenuCommanderNights> {
    SINGLETON_INSTANCE;

    static final Color LAMP = new Color(236, 178, 92);
    private static final Color INK = new Color(240, 233, 221);
    private static final Color FADED = new Color(184, 173, 158);
    private static final Color FELT = new Color(24, 38, 34);
    private static final Color WOOD = new Color(46, 33, 27);
    private static final Color NIGHT = new Color(17, 16, 22);

    private final DragTab tab = new DragTab("Commander Nights");
    private DragCell parentCell;
    private final JPanel page = new JPanel(new MigLayout("insets 18 24 18 24, gap 0, wrap 1, fillx", "[grow, fill]"));
    private final FScrollPanel scroll = new FScrollPanel(new MigLayout("insets 0, gap 0, wrap 1, fillx", "[grow, fill]"), false,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

    /** A deck in the list of the first page. */
    static final class Choice {
        final Deck deck;
        final String label;

        Choice(final Deck deck, final String label) {
            this.deck = deck;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    // ---- small things to draw with -----------------------------------------------------------------------------------------

    /** A rounded panel with a soft light from above. */
    private static class Board extends JPanel {
        private final Color top;
        private final Color bottom;
        private final Color edge;

        Board(final LayoutManager layout, final Color base, final Color edge) {
            super(layout);
            setOpaque(false);
            this.top = mix(base, Color.WHITE, 0.10);
            this.bottom = mix(base, Color.BLACK, 0.25);
            this.edge = edge;
        }

        @Override
        protected void paintComponent(final Graphics g) {
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setPaint(new GradientPaint(0, 0, top, 0, getHeight(), bottom));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g2.setColor(edge);
            g2.setStroke(new BasicStroke(1.4f));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g2.dispose();
        }
    }

    private static Color mix(final Color a, final Color b, final double share) {
        return new Color((int) (a.getRed() * (1 - share) + b.getRed() * share), (int) (a.getGreen() * (1 - share) + b.getGreen() * share),
                (int) (a.getBlue() * (1 - share) + b.getBlue() * share));
    }

    /** A round portrait, with a ring for whoever is worth pointing out. */
    private static final class Portrait extends JComponent {
        private final int index;
        private final Color ring;

        Portrait(final Season.Member m, final int size, final Color ring) {
            this.index = m.avatar;
            this.ring = ring;
            final Dimension d = new Dimension(size, size);
            setPreferredSize(d);
            setMinimumSize(d);
            setToolTipText(feelings(m));
        }

        @Override
        protected void paintComponent(final Graphics g) {
            final Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            final int size = Math.min(getWidth(), getHeight()) - 4;
            final Ellipse2D round = new Ellipse2D.Double(2, 2, size, size);
            FSkin.SkinImage image = FSkin.getAvatars().get(index);
            image = image == null ? FSkin.getAvatars().get(0) : image;
            g2.setColor(WOOD);
            g2.fill(round);
            if (image != null) {
                g2.setClip(round);
                FSkin.drawImage(g2, image, 2, 2, size, size);
                g2.setClip(null);
            }
            g2.setColor(ring == null ? new Color(255, 255, 255, 50) : ring);
            g2.setStroke(new BasicStroke(ring == null ? 1.2f : 2.4f));
            g2.draw(round);
            g2.dispose();
        }
    }

    /** What somebody in the group thinks of the person at the screen, from the games they remember. */
    private static String feelings(final Season.Member m) {
        final Season s = CommanderNights.season();
        final String start = s == null ? "" : m.name + " about " + s.you.name + ": ";
        return m.isYou() ? "You" : TableMemory.describe().stream().filter(x -> !start.isEmpty() && x.startsWith(start)).findFirst()
                .orElse(m.name + " does not know you yet.");
    }

    private static FSkin.SkinnedLabel text(final String s, final int size, final boolean bold, final Color color) {
        final FSkin.SkinnedLabel l = new FSkin.SkinnedLabel(s);
        l.setFont(bold ? FSkin.getBoldFont(size) : FSkin.getFont(size));
        l.setForeground(color);
        return l;
    }

    /** Text that wraps at the width. */
    private static FSkin.SkinnedLabel wrapped(final String s, final int size, final Color color, final int width) {
        return text("<html><div style='width:" + width + "px'>" + escape(s) + "</div></html>", size, false, color);
    }

    private static String escape(final String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static FButton button(final String label, final Runnable action) {
        final FButton b = new FButton(label);
        b.addActionListener(e -> action.run());
        return b;
    }

    // ---- the page --------------------------------------------------------------------------------------------------------------

    VSubmenuCommanderNights() {
        page.setOpaque(false);
        scroll.setOpaque(false);
        scroll.add(page, "growx, pushx");
    }

    private CSubmenuCommanderNights control() {
        return CSubmenuCommanderNights.SINGLETON_INSTANCE;
    }

    void render(final Season s, final boolean planning) {
        page.removeAll();
        if (s == null || planning) {
            planSeason(s);
        } else {
            header(s);
            final JPanel body = new JPanel(new MigLayout("insets 0, gap 16, fillx", "[grow 72, fill][grow 28, fill, 250::]", "[top]"));
            body.setOpaque(false);
            final JPanel left = new JPanel(new MigLayout("insets 0, gap 12, wrap 1, fillx", "[grow, fill]"));
            left.setOpaque(false);
            if (s.stage == Season.Stage.INVITATIONS) {
                tables(s, left);
            } else if (s.stage == Season.Stage.SPOILS) {
                spoils(s, left);
            } else {
                over(s, left);
            }
            chronicle(s, left);
            body.add(left, "growy 0");
            final JPanel right = new JPanel(new MigLayout("insets 0, gap 12, wrap 1, fillx", "[grow, fill]"));
            right.setOpaque(false);
            standings(s, right);
            deck(s, right);
            hall(s, right);
            body.add(right, "growy 0");
            page.add(body, "gaptop 14");
        }
        page.revalidate();
        scroll.revalidate();
        scroll.repaint();
    }

    private void planSeason(final Season before) {
        final Board b = new Board(new MigLayout("insets 26 30 26 30, gap 0, wrap 1, fillx", "[0:700:, grow, fill]"), WOOD, mix(LAMP, NIGHT, 0.45));
        b.add(text("Commander Nights", 34, true, LAMP));
        b.add(wrapped("The same five people, every week. They have their own decks, they remember what you did to them, and they go home and tune "
                + "their lists. Eight nights, then a final. Pick a deck to bring and settle rule zero.", 14, INK, 530), "gaptop 6, gapbottom 20");

        b.add(text("Your deck", 16, true, INK));
        final List<Choice> decks = new ArrayList<>();
        for (final Deck d : FModel.getDecks().getCommander()) {
            if (CommanderNights.problemWith(d) == null) {
                decks.add(new Choice(d, "Mine: " + d.getName()));
            }
        }
        decks.sort(Comparator.comparing(c -> c.label.toLowerCase()));
        final List<Choice> precons = new ArrayList<>();
        for (final Deck d : FModel.getDecks().getCommanderPrecons()) {
            if (CommanderNights.problemWith(d) == null) {
                precons.add(new Choice(d, d.getName() + "  -  " + String.join(" & ", d.getCommanders().stream().map(PaperCard::getName).toList())));
            }
        }
        precons.sort(Comparator.comparing(c -> c.label.toLowerCase()));
        decks.addAll(precons);
        final FComboBox<Choice> choose = new FComboBox<>(decks);
        choose.setMaximumRowCount(24);
        final JPanel row = new JPanel(new MigLayout("insets 0, gap 10, fillx", "[grow, fill, 0::][]"));
        row.setOpaque(false);
        row.add(choose, "h 32!, wmin 0");
        row.add(button("Surprise me", () -> choose.setSelectedIndex((int) (Math.random() * choose.getItemCount()))), "h 32!, w 150!");
        b.add(row, "gaptop 6, gapbottom 20, wmin 0");

        b.add(text("Rule zero", 16, true, INK), "gapbottom 4");
        final ButtonGroup group = new ButtonGroup();
        final RuleZero[] rule = { before == null ? RuleZero.TUNED : before.ruleZero };
        for (final RuleZero r : RuleZero.values()) {
            final FRadioButton radio = new FRadioButton(r.title(), r == rule[0]);
            radio.setOpaque(false);
            radio.addActionListener(e -> rule[0] = r);
            group.add(radio);
            b.add(radio, "h 26!");
            b.add(wrapped(r.text(), 13, FADED, 600), "gapleft 26, gapbottom 8");
        }
        final JPanel buttons = new JPanel(new MigLayout("insets 0, gap 10"));
        buttons.setOpaque(false);
        buttons.add(button(before == null ? "Start the first season" : "Start season " + (before.number + 1),
                () -> control().start(choose.getSelectedItem() == null ? null : choose.getSelectedItem().deck, rule[0])), "h 44!, w 240!");
        if (before != null && before.stage != Season.Stage.OVER) {
            buttons.add(button("Back to the season", () -> control().plan(false)), "h 44!, w 200!");
        }
        b.add(buttons, "gaptop 16");
        page.add(b, "wmax 860, growx 0, alignx center, gaptop 20");
    }

    private void header(final Season s) {
        final JPanel h = new JPanel(new MigLayout("insets 0, gap 0, fillx", "[grow][]"));
        h.setOpaque(false);
        final String when = s.stage == Season.Stage.OVER ? "The season is over" : s.isFinal() ? "The final" : "Night " + s.night + " of " + Season.NIGHTS;
        h.add(text("Commander Nights", 26, true, LAMP));
        h.add(button("New season", () -> control().plan(true)), "h 30!, w 130!, wrap");
        h.add(text("Season " + s.number + "   |   " + when + "   |   " + s.ruleZero.title(), 14, false, FADED), "span 2");
        page.add(h);
    }

    private void tables(final Season s, final JPanel into) {
        into.add(text(s.isFinal() ? "The last table of the season. Everything counts twice." : "Three tables tonight. Where do you sit?", 17, true, INK));
        final JPanel row = new JPanel(new MigLayout("insets 0, gap 12, fillx", s.isFinal() ? "[grow, fill]" : "[grow, fill, sg][grow, fill, sg][grow, fill, sg]", "[fill]"));
        row.setOpaque(false);
        for (final Season.Table t : s.tables) {
            final Board b = new Board(new MigLayout("insets 16, gap 0, wrap 1, fillx", "[grow, fill]", "[][][]push[]"), FELT, new Color(255, 255, 255, 36));
            final JPanel guests = new JPanel(new MigLayout("insets 0, gap 4 6, wrap 2, fillx", "[42!][grow, fill]"));
            guests.setOpaque(false);
            for (final String n : t.guests) {
                final Season.Member m = s.member(n);
                guests.add(new Portrait(m, 40, n.equals(t.target) ? LAMP : null), "w 40!, h 40!");
                final JPanel who = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fillx", "[grow, fill, 0::]"));
                who.setOpaque(false);
                who.add(text(m.name + (m.reigning ? "  (champion)" : ""), 14, true, INK));
                who.add(text(m.commander, 12, false, FADED));
                guests.add(who, "wmin 0");
            }
            b.add(guests);
            b.add(new Rule(), "h 1!, gaptop 12, gapbottom 10");
            final JPanel facts = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fillx", "[grow, fill, 0::]"));
            facts.setOpaque(false);
            facts.add(text(t.rule.title(), 14, true, LAMP));
            facts.add(wrapped(t.rule.text().replace("{", "").replace("}", ""), 12, INK, 165), "gapbottom 8");
            final NightGoal g = t.goal;
            facts.add(text(g.title() + "  +" + g.points(), 14, true, LAMP));
            facts.add(wrapped(g.text(t.target), 12, INK, 165));
            b.add(facts);
            b.add(button("Take a seat", () -> control().play(t)), "h 38!, gaptop 14");
            row.add(b, s.isFinal() ? "wmax 420" : "");
        }
        into.add(row);
    }

    /** A thin line. */
    private static final class Rule extends JComponent {
        @Override
        protected void paintComponent(final Graphics g) {
            g.setColor(new Color(255, 255, 255, 40));
            g.fillRect(0, 0, getWidth(), 1);
        }
    }

    private void spoils(final Season s, final JPanel into) {
        final Board tally = new Board(new MigLayout("insets 12 16 12 16, gap 2, wrap 1, fillx", "[grow, fill]"), WOOD, new Color(255, 255, 255, 30));
        final List<String> points = CommanderNights.lastTally();
        if (!points.isEmpty()) {
            tally.add(text("How the night went", 15, true, LAMP), "gapbottom 4");
            points.forEach(p -> tally.add(text(p, 13, p.startsWith(s.you.name), INK)));
            into.add(tally);
        }
        into.add(text("On the way out somebody opens a binder. Take " + (s.picks == 1 ? "one card" : s.picks + " cards") + " for your deck.", 17, true, INK));
        final JPanel row = new JPanel(new MigLayout("insets 0, gap 12"));
        row.setOpaque(false);
        final List<PaperCard> cuts = CommanderNights.yourCuts();
        for (final Season.Offer o : s.offers) {
            final Board b = new Board(new MigLayout("insets 9, gap 0, wrap 1", "[172!, fill]"), FELT, new Color(255, 255, 255, 36));
            final CardPicturePanel picture = new CardPicturePanel();
            picture.setOpaque(false);
            final PaperCard card = FModel.getMagicDb().getCommonCards().getCard(o.card);
            if (card != null) {
                picture.setItem(card);
            }
            b.add(picture, "w 172!, h 240!");
            b.add(text(o.card, 13, true, INK), "wmax 172, gaptop 6");
            b.add(text(o.kind.text, 11, false, LAMP), "wmax 172");
            b.add(text(o.note.isEmpty() ? " " : o.note, 11, false, FADED), "wmax 172, gapbottom 6");
            final FComboBox<String> out = new FComboBox<>(cuts.stream().map(PaperCard::getName).toList());
            out.setMaximumRowCount(20);
            out.setToolTipText("The card that leaves the deck. The ones it misses least are at the top.");
            b.add(text("goes in for", 11, false, FADED));
            b.add(out, "h 26!, wmin 0, wmax 172");
            b.add(button("Take it", () -> CommanderNights.take(o, out.getSelectedItem())), "h 32!, gaptop 8");
            row.add(b);
        }
        into.add(row);
        into.add(button("My deck is fine as it is", CommanderNights::skip), "h 32!, w 270!, growx 0");
    }

    private void over(final Season s, final JPanel into) {
        final Season.Member champion = s.standings().get(0);
        final Board b = new Board(new MigLayout("insets 26, gap 0, wrap 1, fillx", "[grow, center]"), WOOD, LAMP);
        b.add(new Portrait(champion, 110, LAMP), "w 110!, h 110!");
        b.add(text(champion.isYou() ? "You win season " + s.number + "." : champion.name + " wins season " + s.number + ".", 24, true, LAMP), "gaptop 12");
        b.add(text(champion.commander + ", " + champion.points + " points", 14, false, INK), "gapbottom 16");
        b.add(button("Start season " + (s.number + 1), () -> control().plan(true)), "h 42!, w 220!");
        into.add(b);
        CommanderNights.lastTally().forEach(p -> into.add(text(p, 13, p.startsWith(s.you.name), INK)));
    }

    private void standings(final Season s, final JPanel into) {
        final Board b = new Board(new MigLayout("insets 14, gap 6 8, wrap 3, fillx", "[34!][grow, fill, 0::][]"), NIGHT, new Color(255, 255, 255, 30));
        b.add(text("Standings", 15, true, LAMP), "span 3");
        for (final Season.Member m : s.standings()) {
            b.add(new Portrait(m, 32, m.isYou() ? LAMP : null), "w 32!, h 32!");
            final JPanel who = new JPanel(new MigLayout("insets 0, gap 0, wrap 1, fillx", "[grow, fill, 0::]"));
            who.setOpaque(false);
            who.add(text(m.name, 13, true, INK));
            who.add(text(m.commander, 11, false, FADED));
            b.add(who, "wmin 0");
            final FSkin.SkinnedLabel p = text(String.valueOf(m.points), 17, true, m.isYou() ? LAMP : INK);
            p.setToolTipText(m.wins + (m.wins == 1 ? " win, " : " wins, ") + m.knockouts + (m.knockouts == 1 ? " knockout" : " knockouts"));
            b.add(p, "alignx right");
        }
        into.add(b);
    }

    private void deck(final Season s, final JPanel into) {
        final Board b = new Board(new MigLayout("insets 14, gap 6, wrap 1, fillx", "[grow, fill, 0::]"), NIGHT, new Color(255, 255, 255, 30));
        b.add(text("Your deck", 15, true, LAMP));
        b.add(text(s.you.commander, 13, true, INK));
        if (!s.you.lastChanges.isEmpty()) {
            b.add(wrapped("New: " + String.join(", ", s.you.lastChanges.subList(0, Math.min(5, s.you.lastChanges.size()))), 12, FADED, 170));
        }
        b.add(button("Save a copy to my decks", control()::export), "h 28!, gaptop 4");
        b.add(button("Bring my edited version", control()::bringEdited), "h 28!");
        into.add(b);
    }

    private void hall(final Season s, final JPanel into) {
        if (s.hallOfFame.isEmpty()) {
            return;
        }
        final Board b = new Board(new MigLayout("insets 14, gap 4, wrap 1, fillx", "[grow, fill, 0::]"), NIGHT, new Color(255, 255, 255, 30));
        b.add(text("Hall of fame", 15, true, LAMP));
        s.hallOfFame.stream().limit(6).forEach(x -> b.add(wrapped(x, 12, INK, 170)));
        into.add(b);
    }

    private void chronicle(final Season s, final JPanel into) {
        final Board b = new Board(new MigLayout("insets 14 16 14 16, gap 3, wrap 1, fillx", "[grow, fill, 0::]"), NIGHT, new Color(255, 255, 255, 30));
        b.add(text("What people say", 15, true, LAMP), "gapbottom 2");
        s.chronicle.stream().limit(12).forEach(x -> b.add(text(x, 13, false, x.startsWith("Rumour") ? LAMP : INK)));
        into.add(b);
    }

    // ---- what a page of the home screen has to know ---------------------------------------------------------------------------

    @Override
    public EMenuGroup getGroupEnum() {
        return EMenuGroup.NIGHTS;
    }

    @Override
    public String getMenuTitle() {
        return "The Table";
    }

    @Override
    public EDocID getItemEnum() {
        return EDocID.HOME_COMMANDERNIGHTS;
    }

    @Override
    public EDocID getDocumentID() {
        return EDocID.HOME_COMMANDERNIGHTS;
    }

    @Override
    public DragTab getTabLabel() {
        return tab;
    }

    @Override
    public CSubmenuCommanderNights getLayoutControl() {
        return CSubmenuCommanderNights.SINGLETON_INSTANCE;
    }

    @Override
    public void setParentCell(final DragCell cell0) {
        this.parentCell = cell0;
    }

    @Override
    public DragCell getParentCell() {
        return this.parentCell;
    }

    @Override
    public void populate() {
        final JPanel container = VHomeUI.SINGLETON_INSTANCE.getPnlDisplay();
        container.removeAll();
        container.setLayout(new MigLayout("insets 0, gap 0, fill"));
        container.add(scroll, "grow, push");
        control().refresh();
        if (container.isShowing()) {
            container.validate();
            container.repaint();
        }
    }
}
