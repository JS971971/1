package forge.screens.workshop.views;

import java.awt.Color;

import javax.swing.JPanel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;

import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.gui.framework.IVDoc;
import forge.localinstance.skin.FSkinProp;
import forge.screens.workshop.controllers.CCardDesigner;
import forge.screens.workshop.designer.DesignerForm;
import forge.toolbox.FLabel;
import forge.toolbox.FScrollPane;
import forge.toolbox.FSkin;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;


/** 
 * Assembles Swing components of workshop card designer tab.
 *
 * <br><br><i>(V at beginning of class name denotes a view class.)</i>
 */
public enum VCardDesigner implements IVDoc<CCardDesigner> {
    /** */
    SINGLETON_INSTANCE;

    private static final Color GOOD = new Color(110, 200, 110);
    private static final Color BAD = new Color(255, 160, 90);

    // Fields used with interface IVDoc
    private DragCell parentCell;
    private final DragTab tab = new DragTab(Localizer.getInstance().getMessage("lblCardDesigner"));

    private final FLabel btnNewCard = button("New card", FSkinProp.ICO_NEW, "Start a card of your own");
    private final FLabel btnCopyCard = button("Copy", FSkinProp.ICO_CLIPBOARD, "Make your own version of the card picked in the catalog");
    private final FLabel btnSaveCard = button("Save card", FSkinProp.ICO_SAVE, "Save it and put it in the game right away");
    private final FLabel btnDeleteCard = button("Delete", FSkinProp.ICO_DELETE, "Delete this card of yours");
    private final FLabel lblStatus = new FLabel.Builder().fontSize(13).fontAlign(SwingConstants.LEFT).build();
    private DesignerForm form;

    private static FLabel button(final String text, final FSkinProp icon, final String tooltip) {
        return new FLabel.Builder().opaque(true).hoverable(true).text(text).tooltip(tooltip).fontSize(13)
            .icon(FSkin.getIcon(icon)).enabled(true).build();
    }

    //========== Constructor
    VCardDesigner() {
        btnSaveCard.setEnabled(false); // until there are changes to save
        btnCopyCard.setEnabled(false);
        btnDeleteCard.setEnabled(false);
    }

    public FLabel getBtnNewCard() {
        return btnNewCard;
    }

    public FLabel getBtnCopyCard() {
        return btnCopyCard;
    }

    public FLabel getBtnSaveCard() {
    	return btnSaveCard;
    }

    public FLabel getBtnDeleteCard() {
        return btnDeleteCard;
    }

    public DesignerForm getForm() {
        if (form == null) {
            form = new DesignerForm(getLayoutControl());
            form.show(null);
        }
        return form;
    }

    public void setStatus(final String text, final boolean good) {
        lblStatus.setText(text);
        lblStatus.setToolTipText(text.isEmpty() ? null : text);
        lblStatus.setForeground(good ? GOOD : BAD);
    }

    //========== Overridden methods

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getDocumentID()
     */
    @Override
    public EDocID getDocumentID() {
        return EDocID.WORKSHOP_CARDDESIGNER;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getTabLabel()
     */
    @Override
    public DragTab getTabLabel() {
        return tab;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getLayoutControl()
     */
    @Override
    public CCardDesigner getLayoutControl() {
        return CCardDesigner.SINGLETON_INSTANCE;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#setParentCell(forge.gui.framework.DragCell)
     */
    @Override
    public void setParentCell(final DragCell cell0) {
        this.parentCell = cell0;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getParentCell()
     */
    @Override
    public DragCell getParentCell() {
        return this.parentCell;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#populate()
     */
    @Override
    public void populate() {
        final JPanel body = parentCell.getBody();
        body.setLayout(new MigLayout("insets 4, gap 4, wrap 4, hidemode 3", "[grow, fill][grow, fill][grow, fill][grow, fill]", "[]4[grow, fill]4[]"));
        body.add(btnNewCard, "h 28!, sg buttons");
        body.add(btnCopyCard, "h 28!, sg buttons");
        body.add(btnSaveCard, "h 28!, sg buttons");
        body.add(btnDeleteCard, "h 28!, sg buttons");
        final FScrollPane scroll = new FScrollPane(getForm(), false, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        body.add(scroll, "span 4, grow, push, w 100:200:, h 100:200:");
        body.add(lblStatus, "span 4, growx, h 22!, w 100:200:");
    }
}
