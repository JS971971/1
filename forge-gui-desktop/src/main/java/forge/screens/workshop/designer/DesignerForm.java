package forge.screens.workshop.designer;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javax.swing.JPanel;
import javax.swing.Scrollable;

import forge.card.CardRarity;
import forge.game.keyword.Keyword;
import forge.gui.card.creator.AbilityDesign;
import forge.gui.card.creator.CardDesign;
import forge.gui.card.creator.KeywordChoice;
import forge.localinstance.skin.FSkinProp;
import forge.screens.workshop.controllers.CCardDesigner;
import forge.toolbox.FComboBox;
import forge.toolbox.FLabel;
import forge.toolbox.FScrollPane;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinnedPanel;
import forge.toolbox.FTextArea;
import forge.toolbox.FTextField;
import net.miginfocom.swing.MigLayout;

/** The card creator's form. It is rebuilt whenever a choice changes which boxes are needed. */
@SuppressWarnings("serial")
public final class DesignerForm extends JPanel implements Scrollable {
    private record Rarity(CardRarity value) {
        @Override
        public String toString() {
            return value.getLongName();
        }
    }
    private static final List<Rarity> RARITIES = Arrays.stream(CardRarity.FILTER_OPTIONS).map(Rarity::new).toList();
    private static final List<String> TYPES = List.of("Creature", "Artifact", "Enchantment", "Land", "Instant", "Sorcery", "Planeswalker");
    private static final List<Keyword> COMMON = KeywordChoice.COMMON;

    private final CCardDesigner controller;
    private CardDesign design;
    private boolean showExtra;
    private final List<AbilityPanel> abilityPanels = new ArrayList<>();

    public DesignerForm(final CCardDesigner controller) {
        super(new MigLayout("insets 4, gap 6, wrap, hidemode 3", "[grow, fill]"));
        this.controller = controller;
        setOpaque(false);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            private int width;

            @Override
            public void componentResized(final java.awt.event.ComponentEvent e) {
                if (getWidth() != width) {
                    width = getWidth();
                    layOutAgain();
                }
            }
        });
    }

    /** Rows only know how many lines they need once they have a width, so they are measured a second time. */
    private void layOutAgain() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            invalidateAll(this);
            revalidate();
            repaint();
        });
    }

    private static void invalidateAll(final java.awt.Container c) {
        for (final java.awt.Component child : c.getComponents()) {
            if (child instanceof java.awt.Container k) {
                invalidateAll(k);
            }
        }
        c.invalidate();
    }

    /** Shows a design, or an explanation of what to do when there isn't one. */
    public void show(final CardDesign design0) {
        if (design != design0) {
            showExtra = false;
        }
        design = design0;
        rebuild();
    }

    private void rebuild() {
        final FScrollPane scroll = (FScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(FScrollPane.class, this);
        final int at = scroll == null ? 0 : scroll.getVerticalScrollBar().getValue();
        removeAll();
        abilityPanels.clear();
        if (design == null) {
            add(empty());
        } else {
            add(basics());
            add(keywords());
            for (int i = 0; i < design.abilities.size(); i++) {
                final int index = i;
                final AbilityDesign a = design.abilities.get(i);
                final AbilityPanel panel = new AbilityPanel(design, a, controller::designChanged, this::choiceChanged);
                abilityPanels.add(panel);
                add(panel.build(i + 1,
                    index == 0 ? null : () -> {
                        java.util.Collections.swap(design.abilities, index, index - 1);
                        choiceChanged();
                    }, () -> {
                        design.abilities.remove(index);
                        choiceChanged();
                    }));
            }
            add(adding());
            add(extra());
        }
        revalidate();
        repaint();
        layOutAgain();
        if (scroll != null) {
            javax.swing.SwingUtilities.invokeLater(() -> {
                scroll.validate();
                scroll.getVerticalScrollBar().setValue(at);
            });
        }
    }

    private void choiceChanged() {
        // a box may still be reporting the change, so it is replaced only after it is done
        javax.swing.SwingUtilities.invokeLater(() -> {
            rebuild();
            controller.designChanged();
        });
    }

    private JPanel empty() {
        final SkinnedPanel box = FormParts.box();
        box.add(FormParts.heading("Make your own card"));
        final FTextArea help = new FTextArea("Press New card to start from nothing.\n\nOr click any card in the catalog and press "
            + "Copy to make your own version of it. The original isn't changed.");
        help.setFocusable(false);
        help.setFont(FSkin.getFont(14));
        box.add(help, "growx, w 50:100:");
        return box;
    }

    private JPanel basics() {
        final SkinnedPanel box = FormParts.box();
        final JPanel first = FormParts.flow();
        first.add(FormParts.text("Name"));
        first.add(FormParts.sized(FormParts.field(design.name, "Scrapyard Drake", null, s -> {
            design.name = s;
            abilityPanels.forEach(AbilityPanel::updateText);
            controller.designChanged();
        }), 260));
        first.add(FormParts.text("Rarity"));
        final Rarity rarity = RARITIES.stream().filter(r -> r.value() == controller.getRarity()).findFirst().orElse(RARITIES.get(0));
        first.add(FormParts.sized(FormParts.combo(RARITIES, rarity, r -> controller.setRarity(r.value())), 120));
        box.add(first, "growx");

        final JPanel mana = FormParts.flow();
        mana.add(FormParts.text("Mana cost"));
        final FTextField cost = FormParts.sized(FormParts.field(design.manaCost, "2 R", "Type it, such as 2 R R or X G, or use the buttons", s -> {
            design.manaCost = s;
            controller.designChanged();
        }), 110);
        mana.add(cost);
        final Object[][] symbols = {{"W", FSkinProp.IMG_MANA_W}, {"U", FSkinProp.IMG_MANA_U}, {"B", FSkinProp.IMG_MANA_B},
            {"R", FSkinProp.IMG_MANA_R}, {"G", FSkinProp.IMG_MANA_G}, {"C", FSkinProp.IMG_MANA_COLORLESS}};
        for (final Object[] symbol : symbols) {
            final FLabel b = new FLabel.Builder().icon(FSkin.getImage((FSkinProp) symbol[1])).iconScaleAuto(true).iconScaleFactor(1)
                .iconInBackground().hoverable().tooltip("Add {" + symbol[0] + "}").build();
            b.setCommand((Runnable) () -> cost.setText(addSymbol(cost.getText(), (String) symbol[0])));
            mana.add(FormParts.sized(b, 25));
        }
        mana.add(FormParts.sized(FormParts.button("+1", "One more mana of any kind", () -> cost.setText(addSymbol(cost.getText(), "1"))), 32));
        mana.add(FormParts.sized(FormParts.button("X", "Add {X}", () -> cost.setText(addSymbol(cost.getText(), "X"))), 28));
        mana.add(FormParts.sized(FormParts.button("Clear", "No mana cost", () -> cost.setText("")), 50));
        box.add(mana, "growx");

        final JPanel types = FormParts.flow();
        types.add(FormParts.text("Type"));
        types.add(type("Legendary", design.supertypes, false));
        TYPES.forEach(t -> types.add(type(t, design.types, true)));
        box.add(types, "growx");

        final JPanel stats = FormParts.flow();
        stats.add(FormParts.text("Subtypes"));
        stats.add(FormParts.sized(FormParts.field(design.subtypes, "Goblin Warrior", "Creature types, or Equipment, Aura, Vehicle… New ones are fine.", s -> {
            final boolean sized = design.hasSize();
            design.subtypes = s;
            if (sized != design.hasSize()) {
                choiceChanged();
            } else {
                controller.designChanged();
            }
        }), 200));
        if (design.hasSize()) {
            stats.add(FormParts.text("Power"));
            stats.add(FormParts.sized(FormParts.field(design.power, "2", null, s -> {
                design.power = s;
                controller.designChanged();
            }), 42));
            stats.add(FormParts.text("Toughness"));
            stats.add(FormParts.sized(FormParts.field(design.toughness, "2", null, s -> {
                design.toughness = s;
                controller.designChanged();
            }), 42));
        }
        if (design.types.contains("Planeswalker")) {
            stats.add(FormParts.text("Loyalty"));
            stats.add(FormParts.sized(FormParts.field(design.loyalty, "3", null, s -> {
                design.loyalty = s;
                controller.designChanged();
            }), 42));
        }
        box.add(stats, "growx");

        final JPanel art = FormParts.flow();
        art.add(FormParts.text("Picture"));
        art.add(FormParts.sized(FormParts.button(controller.hasArt() ? "Change…" : "Choose…", "A picture from your computer. It is cropped to fit the card.",
            controller::chooseArt), 80));
        if (controller.hasArt()) {
            art.add(FormParts.sized(FormParts.button("Remove", "Go back to no picture", controller::removeArt), 70));
        }
        art.add(FormParts.text("Artist"));
        art.add(FormParts.sized(FormParts.field(controller.getArtist(), "you", null, controller::setArtist), 160));
        box.add(art, "growx");
        return box;
    }

    /** Adds to the cost the way it is printed: numbers add up, and colors go after them. */
    static String addSymbol(final String cost, final String symbol) {
        final List<String> parts = new ArrayList<>(Arrays.asList(cost.trim().split("\\s+")));
        parts.removeIf(String::isEmpty);
        if ("1".equals(symbol)) {
            for (int i = 0; i < parts.size(); i++) {
                if (parts.get(i).matches("\\d{1,3}")) {
                    parts.set(i, String.valueOf(Integer.parseInt(parts.get(i)) + 1));
                    return String.join(" ", parts);
                }
            }
            parts.add(!parts.isEmpty() && "X".equalsIgnoreCase(parts.get(0)) ? 1 : 0, symbol);
        } else if ("X".equals(symbol)) {
            parts.add(0, symbol);
        } else {
            parts.add(symbol);
        }
        return String.join(" ", parts);
    }

    private javax.swing.JComponent type(final String type, final java.util.Set<String> in, final boolean changesForm) {
        return FormParts.check(type, in.contains(type), null, v -> {
            if (v) {
                in.add(type);
            } else {
                in.remove(type);
            }
            if (changesForm) {
                if (v && (type.equals("Instant") || type.equals("Sorcery"))) {
                    in.retainAll(List.of(type, "Kindred"));
                } else if (v) {
                    in.removeAll(List.of("Instant", "Sorcery"));
                }
                choiceChanged();
            } else {
                controller.designChanged();
            }
        });
    }

    private JPanel keywords() {
        final SkinnedPanel box = FormParts.box();
        box.add(FormParts.heading("Abilities by name"));
        final List<String> others = new ArrayList<>(design.keywords);
        final JPanel common = FormParts.flow();
        for (final Keyword k : COMMON) {
            final String name = k.toString();
            others.remove(name);
            common.add(FormParts.check(name, design.keywords.contains(name), k.getReminderText(), v -> {
                design.keywords.remove(name);
                if (v) {
                    design.keywords.add(Math.min(commonCount(), design.keywords.size()), name);
                }
                controller.designChanged();
            }));
        }
        // all as wide as the widest, so they line up in columns
        final int widest = Arrays.stream(common.getComponents()).mapToInt(c -> c.getPreferredSize().width).max().orElse(118) + 4;
        Arrays.stream(common.getComponents()).forEach(c -> FormParts.width((javax.swing.JComponent) c, widest));
        box.add(common, "growx");

        final JPanel more = FormParts.flow();
        more.add(FormParts.text("Others"));
        final FTextField typed = FormParts.sized(FormParts.field(KeywordChoice.listToText(others), "ward 2, cycling 1 R",
            "Type abilities with commas between them, or pick from the list", s -> {
                design.keywords.removeIf(k -> !isCommon(k));
                design.keywords.addAll(KeywordChoice.listFromText(s));
                controller.designChanged();
            }), 330);
        more.add(typed);
        final List<Object> choices = new ArrayList<>(List.of("Browse all…"));
        KeywordChoice.all().stream().filter(k -> !COMMON.contains(k.keyword)).forEach(choices::add);
        final FComboBox<Object> browse = FormParts.combo(choices, choices.get(0), v -> {
            if (v instanceof KeywordChoice k) {
                final String now = typed.getText().trim().replaceFirst(",$", "");
                typed.setText(now + (now.isEmpty() ? "" : ", ") + k.getExample());
                typed.setToolTipText(k + ": " + k.getHelp());
            }
        });
        more.add(FormParts.sized(browse, 150));
        box.add(more, "growx");
        return box;
    }

    private static boolean isCommon(final String script) {
        return COMMON.stream().anyMatch(k -> k.toString().equals(script));
    }

    private int commonCount() {
        return (int) design.keywords.stream().filter(DesignerForm::isCommon).count();
    }

    private JPanel adding() {
        final SkinnedPanel box = FormParts.box();
        box.add(FormParts.heading(design.abilities.isEmpty() ? "What it does" : "Add another ability"));
        final JPanel row = FormParts.flow();
        if (design.isSpell()) {
            row.add(adder("+ When this spell resolves", "What the instant or sorcery does", AbilityDesign.Kind.SPELL));
        }
        row.add(adder("+ When something happens", "Enters, attacks, dies, your upkeep, you cast a spell…", AbilityDesign.Kind.TRIGGERED));
        row.add(adder("+ Pay a cost to use it", "Tap, mana, sacrifice, or loyalty", AbilityDesign.Kind.ACTIVATED));
        row.add(adder("+ Always on", "Boost your creatures, make spells cheaper, can't be blocked…", AbilityDesign.Kind.ALWAYS));
        box.add(row, "growx");
        return box;
    }

    private FLabel adder(final String label, final String tooltip, final AbilityDesign.Kind kind) {
        return FormParts.sized(FormParts.button(label, tooltip, () -> {
            final AbilityDesign a = new AbilityDesign(kind);
            a.usesLoyalty = kind == AbilityDesign.Kind.ACTIVATED && design.types.contains("Planeswalker");
            final boolean attaches = design.subtypes.toLowerCase(Locale.ROOT).matches(".*(equipment|aura).*");
            if (attaches && kind == AbilityDesign.Kind.ALWAYS) {
                a.cover = AbilityDesign.Cover.ATTACHED;
            }
            design.abilities.add(a);
            choiceChanged();
        }), 190);
    }

    /** Script the boxes don't cover. It stays out of the way until it's needed. */
    private JPanel extra() {
        final SkinnedPanel box = FormParts.box();
        if (design.extra.isBlank() && !showExtra) {
            final JPanel row = FormParts.flow();
            row.add(FormParts.sized(FormParts.button("Advanced: add Forge script", "For anything the boxes above can't do", () -> {
                showExtra = true;
                rebuild();
            }), 210));
            box.add(row);
            return box;
        }
        box.add(FormParts.heading("Extra Forge script"));
        final FTextArea note = new FTextArea("These lines are part of the card too. Lines copied from another card end up here.");
        note.setFocusable(false);
        note.setFont(FSkin.getFont(12));
        box.add(note, "growx, w 50:100:");
        final FTextArea area = new FTextArea(design.extra);
        area.setEditable(true);
        area.setFocusable(true);
        area.setOpaque(true);
        area.setBackground(FSkin.getColor(FSkin.Colors.CLR_THEME));
        area.setLineWrap(true);
        area.setFont(FSkin.getFont(12));
        area.setRows(4);
        area.getDocument().addDocumentListener(new FTextField.ChangeListener() {
            @Override
            public void textChanged() {
                design.extra = area.getText();
                controller.designChanged();
            }
        });
        box.add(area, "growx, w 50:100:");
        return box;
    }

    // Fits the form to the width it is given, so rows wrap instead of running off the side
    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(final Rectangle visible, final int orientation, final int direction) {
        return 24;
    }

    @Override
    public int getScrollableBlockIncrement(final Rectangle visible, final int orientation, final int direction) {
        return visible.height - 24;
    }
}
