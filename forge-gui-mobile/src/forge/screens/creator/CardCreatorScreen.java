package forge.screens.creator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import forge.Forge;
import forge.Graphics;
import forge.assets.FSkinFont;
import forge.card.CardRenderer;
import forge.card.CardZoom;
import forge.gui.card.CardScriptInfo;
import forge.gui.card.creator.CardDesign;
import forge.gui.card.creator.CustomCards;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.screens.FScreen;
import forge.toolbox.FButton;
import forge.toolbox.FChoiceList;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FLabel;
import forge.toolbox.FList;
import forge.toolbox.FOptionPane;
import forge.toolbox.FScrollPane;
import forge.toolbox.FTextArea;
import forge.toolbox.GuiChoose;

/** The player's own cards, and the way to make new ones. */
public class CardCreatorScreen extends FScreen {
    private static final int MOST_FOUND = 200;

    private final FButton btnNew = add(new FButton("New card", e -> Forge.openScreen(CardDesignerScreen.newCard())));
    private final FButton btnCopy = add(new FButton("Copy a card", e -> copyCard()));
    private final FTextArea lblEmpty = add(new FTextArea(false, "Cards you make show up here.\n\nPress New card to start from nothing, "
        + "or Copy a card to make your own version of a real one. The original isn't changed."));
    private final CardRows rows = add(new CardRows());

    public CardCreatorScreen() {
        super("Card Creator");
        lblEmpty.setFont(FSkinFont.get(14));
        lblEmpty.setTextColor(FLabel.getInlineLabelColor());
    }

    @Override
    public void onActivate() {
        super.onActivate();
        rows.refresh();
        lblEmpty.setVisible(rows.cards.isEmpty());
    }

    @Override
    protected void doLayout(final float startY, final float width, final float height) {
        final float gap = FormParts.GAP;
        final float w = (width - 3 * gap) / 2;
        final float h = FormParts.ROW_HEIGHT * 1.15f;
        btnNew.setBounds(gap, startY + gap, w, h);
        btnCopy.setBounds(2 * gap + w, startY + gap, w, h);
        final float y = startY + h + 2 * gap;
        rows.setBounds(0, y, width, height - y);
        lblEmpty.setBounds(3 * gap, y + 3 * gap, width - 6 * gap, height - y - 3 * gap);
    }

    /** The player's own cards, by name. */
    private static List<PaperCard> ownCards() {
        final Map<String, PaperCard> found = new LinkedHashMap<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (c.getRules().isCustom()) {
                found.putIfAbsent(c.getName(), c);
            }
        }
        final List<PaperCard> cards = new ArrayList<>(found.values());
        cards.sort(Comparator.comparing(PaperCard::getName, String.CASE_INSENSITIVE_ORDER));
        return cards;
    }

    private void copyCard() {
        FOptionPane.showInputDialog("Copy which card?", typed -> {
            if (typed == null || typed.isBlank()) {
                return;
            }
            final String wanted = typed.trim().toLowerCase(Locale.ROOT);
            final List<PaperCard> found = FModel.getMagicDb().getCommonCards().getUniqueCards().stream()
                .filter(c -> c.getName().toLowerCase(Locale.ROOT).contains(wanted))
                .sorted(Comparator.comparing((PaperCard c) -> !c.getName().equalsIgnoreCase(wanted))
                    .thenComparing(c -> !c.getName().toLowerCase(Locale.ROOT).startsWith(wanted))
                    .thenComparing(PaperCard::getName))
                .limit(MOST_FOUND).collect(Collectors.toList());
            if (found.isEmpty()) {
                FOptionPane.showMessageDialog("No card has \"" + typed.trim() + "\" in its name.", "Copy a card");
            } else if (found.size() == 1 || found.get(0).getName().equalsIgnoreCase(wanted)) {
                copy(found.get(0));
            } else {
                GuiChoose.oneOrNone("Copy which card?", found, c -> {
                    if (c != null) {
                        copy(c);
                    }
                });
            }
        });
    }

    private static void copy(final PaperCard card) {
        final String text = scriptOf(card);
        if (text == null) {
            FOptionPane.showErrorDialog("The script for " + card.getName() + " couldn't be found, so there is nothing to copy.");
            return;
        }
        final CardDesign d = CardDesign.fromScript(text);
        d.name = "My " + d.name;
        Forge.openScreen(CardDesignerScreen.copyOf(d, card.getRarity()));
    }

    private static String scriptOf(final PaperCard card) {
        try {
            if (card.getRules().isCustom()) {
                return CustomCards.readScript(card.getName());
            }
            final CardScriptInfo info = CardScriptInfo.getScriptFor(card.getRules());
            return info == null ? null : info.getText();
        } catch (final java.io.IOException e) {
            return null;
        }
    }

    private static void open(final PaperCard card) {
        final String text = scriptOf(card);
        if (text == null) {
            FOptionPane.showErrorDialog("The file for " + card.getName() + " couldn't be read.");
            return;
        }
        Forge.openScreen(CardDesignerScreen.edit(CardDesign.fromScript(text), card));
    }

    private static final class CardRows extends FScrollPane {
        private List<PaperCard> cards = new ArrayList<>();

        private void refresh() {
            cards = ownCards();
            clear();
            for (int i = 0; i < cards.size(); i++) {
                add(new CardRow(cards.get(i), i));
            }
            revalidate();
        }

        @Override
        protected ScrollBounds layoutAndGetScrollBounds(final float visibleWidth, final float visibleHeight) {
            final float h = CardRenderer.getCardListItemHeight(false) + 2 * FList.PADDING;
            float y = 0;
            for (final FDisplayObject row : getChildren()) {
                row.setBounds(0, y, visibleWidth, h);
                y += h;
            }
            return new ScrollBounds(visibleWidth, y);
        }
    }

    /** One of the player's cards. Tap to change it, hold to see it. */
    private static final class CardRow extends FDisplayObject {
        private final PaperCard card;
        private final int index;

        private CardRow(final PaperCard card, final int index) {
            this.card = card;
            this.index = index;
        }

        @Override
        public boolean tap(final float x, final float y, final int count) {
            open(card);
            return true;
        }

        @Override
        public boolean longPress(final float x, final float y) {
            CardZoom.show(card);
            return true;
        }

        @Override
        public void draw(final Graphics g) {
            g.fillRect(index % 2 == 0 ? FChoiceList.getItemColor() : FChoiceList.getAltItemColor(), 0, 0, getWidth(), getHeight());
            final float pad = FList.PADDING;
            CardRenderer.drawCardListItem(g, FSkinFont.get(14), FLabel.getDefaultTextColor(), card, 0, null,
                pad, pad, getWidth() - 2 * pad, getHeight() - 2 * pad, false);
        }
    }
}
