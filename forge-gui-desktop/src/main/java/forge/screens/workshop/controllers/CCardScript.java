package forge.screens.workshop.controllers;

import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.util.Arrays;
import java.util.Map.Entry;

import javax.swing.JTextPane;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.Style;
import javax.swing.text.StyledDocument;

import com.google.common.collect.ImmutableList;

import forge.Singletons;
import forge.card.CardDb;
import forge.card.CardRules;
import forge.game.card.Card;
import forge.gui.card.CardScriptInfo;
import forge.gui.card.CardScriptParser;
import forge.gui.framework.FScreen;
import forge.gui.framework.ICDoc;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.screens.workshop.menus.WorkshopFileMenu;
import forge.screens.workshop.views.VCardDesigner;
import forge.screens.workshop.views.VCardScript;
import forge.screens.workshop.views.VWorkshopCatalog;
import forge.toolbox.FOptionPane;
import forge.util.Localizer;

/**
 * Controls the "card script" panel in the workshop UI.
 *
 * <br><br><i>(C at beginning of class name denotes a control class.)</i>
 *
 */
public enum CCardScript implements ICDoc {
    SINGLETON_INSTANCE;

    private PaperCard currentCard;
    /** The card still picked in the catalog while the form holds a new one. */
    private PaperCard parkedCard;
    private CardScriptInfo currentScriptInfo;
    private boolean isTextDirty;
    private boolean switchInProgress;
    private boolean refreshing;

    CCardScript() {
        VCardScript.SINGLETON_INSTANCE.getTxtScript().getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void removeUpdate(final DocumentEvent arg0) {
                updateDirtyFlag();
            }
            @Override
            public void insertUpdate(final DocumentEvent arg0) {
                updateDirtyFlag();
            }
            @Override
            public void changedUpdate(final DocumentEvent arg0) {
                //Plain text components do not fire these events
            }
        });
        VCardScript.SINGLETON_INSTANCE.getTxtScript().addFocusListener(new FocusListener() {
            @Override
            public void focusLost(final FocusEvent e) {
                if (CCardDesigner.SINGLETON_INSTANCE.isActive()) {
                    CCardDesigner.SINGLETON_INSTANCE.scriptEdited(VCardScript.SINGLETON_INSTANCE.getTxtScript().getText());
                } else {
                    highlightErrors(); // the text stays as it was typed, to be saved or not
                }
            }
            @Override
            public void focusGained(final FocusEvent e) {
            }
        });
    }

    private void updateDirtyFlag() {
        final boolean isTextNowDirty = !refreshing && currentScriptInfo != null && !VCardScript.SINGLETON_INSTANCE.getTxtScript().getText().equals(currentScriptInfo.getText());
        if (isTextDirty == isTextNowDirty) { return; }
        isTextDirty = isTextNowDirty;
        VCardDesigner.SINGLETON_INSTANCE.getBtnSaveCard().setEnabled(hasChanges());
        updateTab();
    }

    void updateTab() {
        VCardScript.SINGLETON_INSTANCE.getTabLabel().setText((hasChanges() ? "*" : "") + "Card Script");
        WorkshopFileMenu.updateSaveEnabled();
    }

    /** Shows the script the card creator's form has written, without counting that as typing. */
    void setDesignerText(final String text) {
        final JTextPane txtScript = VCardScript.SINGLETON_INSTANCE.getTxtScript();
        refreshing = true;
        try {
            if (!txtScript.getText().equals(text)) {
                txtScript.setText(text);
                txtScript.setCaretPosition(0);
            }
            txtScript.setEditable(CCardDesigner.SINGLETON_INSTANCE.isActive());
            highlightErrors();
        } finally {
            refreshing = false;
        }
    }

    /** The form now holds a card that isn't the one picked in the catalog. */
    void designerOpened() {
        parkedCard = VWorkshopCatalog.SINGLETON_INSTANCE.getCardManager().getSelectedItem();
        currentCard = null;
        currentScriptInfo = null;
        isTextDirty = false;
    }

    void designerSaved(final PaperCard card) {
        parkedCard = null;
        currentCard = card;
        currentScriptInfo = null;
        isTextDirty = false;
        CardScriptInfo.forget(card.getRules().getNormalizedName());
    }

    void forgetCard() {
        parkedCard = null;
        currentCard = null;
        currentScriptInfo = null;
        isTextDirty = false;
    }

    /** Stops the catalog from opening whichever card it lands on while its list is being rebuilt. */
    public boolean isSelectionPaused() {
        return switchInProgress;
    }

    public void setSelectionPaused(final boolean paused) {
        switchInProgress = paused;
    }

    public PaperCard getCurrentCard() {
        return currentCard;
    }

    public void showCard(final PaperCard card) {
        if (currentCard == card || switchInProgress) { return; }
        // the list announces its picked card again now and then, which mustn't push aside a card being made
        if (card == parkedCard && CCardDesigner.SINGLETON_INSTANCE.isActive()) { return; }

        if (!canSwitchAway(true)) { //ensure current card saved before changing to a different card
            VWorkshopCatalog.SINGLETON_INSTANCE.getCardManager().setSelectedItem(currentCard); //return selection to current card //TODO: fix so clicking away again doesn't cause weird selection problems
            return;
        }

        parkedCard = null;
        currentCard = card;
        // the player's own cards open on the card creator's form, which keeps the script for them
        currentScriptInfo = card != null && !card.getRules().isCustom() ? CardScriptInfo.getScriptFor(currentCard.getRules()) : null;
        isTextDirty = false;
        CCardDesigner.SINGLETON_INSTANCE.cardSelected(card);
        refresh();
    }

    public void refresh() {
        if (refreshing || CCardDesigner.SINGLETON_INSTANCE.isActive()) { return; }
        refreshing = true;
        try {
            refreshScript();
        } finally {
            refreshing = false;
        }
    }

    private void refreshScript() {
        final JTextPane txtScript = VCardScript.SINGLETON_INSTANCE.getTxtScript();
        txtScript.setText(currentScriptInfo != null ? currentScriptInfo.getText() : "");
        // real cards are only for developers to change: everyone else makes a copy
        txtScript.setEditable(currentScriptInfo != null && currentScriptInfo.canEdit() && ForgePreferences.DEV_MODE);
        txtScript.setCaretPosition(0); //keep scrolled to top
        highlightErrors();
    }

    private void highlightErrors() {
        final StyledDocument doc = VCardScript.SINGLETON_INSTANCE.getDoc();
        final Style error = VCardScript.SINGLETON_INSTANCE.getErrorStyle();
        final Style empty = VCardScript.SINGLETON_INSTANCE.getEmptyStyle();
        doc.setCharacterAttributes(0, doc.getLength(), empty, true);
        final boolean designing = CCardDesigner.SINGLETON_INSTANCE.isActive();
        if (designing || FModel.getPreferences().getPrefBoolean(FPref.DEV_WORKSHOP_SYNTAX) && currentScriptInfo != null) {
            for (final Entry<Integer, Integer> region : new CardScriptParser(VCardScript.SINGLETON_INSTANCE.getTxtScript().getText()).getErrorRegions().entrySet()) {
                doc.setCharacterAttributes(region.getKey(), region.getValue(), error, true);
            }
        }
    }

    public boolean hasChanges() {
        return currentScriptInfo != null && isTextDirty || CCardDesigner.SINGLETON_INSTANCE.hasChanges();
    }

    private static final ImmutableList<String> switchAwayOptions = ImmutableList.of(
        Localizer.getInstance().getMessage("lblSave"),
        Localizer.getInstance().getMessage("lblDontSave"),
        Localizer.getInstance().getMessage("lblCancel")
    );
    public boolean canSwitchAway(final boolean isCardChanging) {
        if (switchInProgress) { return false; }
        if (!hasChanges()) { return true; }

        switchInProgress = true;
        Singletons.getControl().ensureScreenActive(FScreen.WORKSHOP_SCREEN); //ensure Workshop is active before showing dialog
        final int choice = FOptionPane.showOptionDialog(
                Localizer.getInstance().getMessage("lblSaveChangesToDestConfirm", CCardDesigner.SINGLETON_INSTANCE.isActive()
                    ? CCardDesigner.SINGLETON_INSTANCE.getCardName() : currentCard.toString()),
                Localizer.getInstance().getMessage("lblSaveChangesConfirm"),
                FOptionPane.QUESTION_ICON,
                switchAwayOptions);
        switchInProgress = false;

        if (choice == -1 || choice == 2) { return false; }

        if (choice == 0 && !saveChanges()) { return false; }

        if (!isCardChanging) {
            refresh(); //refresh if current card isn't changing to restore script text from file
        }
        return true;
    }

    public boolean saveChanges() {
        final String text = VCardScript.SINGLETON_INSTANCE.getTxtScript().getText();
        if (CCardDesigner.SINGLETON_INSTANCE.isActive()) {
            CCardDesigner.SINGLETON_INSTANCE.scriptEdited(text); //in case the script box still has the focus
            return !hasChanges() || CCardDesigner.SINGLETON_INSTANCE.save();
        }
        if (!hasChanges()) { return true; } //not need if text hasn't been changed

        if (!currentScriptInfo.trySetText(text)) {
            return false;
        }

        updateDirtyFlag();

        final String oldName = currentCard.getName();

        final CardRules newRules = new CardRules.Reader().readCard(Arrays.asList(text.split("\n")));
        final CardDb cardDb = newRules.isVariant() ? FModel.getMagicDb().getVariantCards() :
            FModel.getMagicDb().getCommonCards();

        cardDb.getEditor().putCard(newRules);
        if (newRules.getName().equals(oldName)) {
            Card.updateCard(currentCard);
        } else {
            currentCard = cardDb.getCard(newRules.getName());
        }

        VWorkshopCatalog.SINGLETON_INSTANCE.getCardManager().repaint();
        VWorkshopCatalog.SINGLETON_INSTANCE.getCDetailPicture().showItem(currentCard);
        refresh();
        return true;
    }

    //========== Overridden methods

    @Override
    public void register() {
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.ICDoc#initialize()
     */
    @Override
    public void initialize() {
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.ICDoc#update()
     */
    @Override
    public void update() {
    }
}
