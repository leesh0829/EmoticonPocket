package app.conpocket;

import org.junit.Test;
import static org.junit.Assert.*;

public class PopupSelectionTest {
    @Test public void bothHalvesOfWideShortcutsUseTheFinalFingerPosition(){
        int[] spans={1,1,1,1,1,1,1,1,1,1,1,1,2,2,2};
        for(int column=0;column<6;column++){
            PopupSelection selection=new PopupSelection(6,spans);selection.open(6);
            selection.hover(50,50,600,300);
            assertEquals(12+column/2,selection.release(column*100+50,250,600,300));
        }
        PopupSelection selection=new PopupSelection(6,new int[]{2,3,2});selection.open(-1);
        assertEquals(-1,selection.hover(550,50,600,200));
        assertEquals(2,selection.release(150,150,600,200));
    }
    @Test public void releaseUsesFinalFingerPositionRatherThanLastMove() {
        PopupSelection selection = new PopupSelection(3, 12);
        selection.open(0);
        selection.hover(50, 50, 300, 400);
        assertEquals(11, selection.release(250, 350, 300, 400));
    }
    @Test public void allTwelveMacroCellsAreSelectable() {
        for (int i = 0; i < 12; i++) {
            PopupSelection selection = new PopupSelection(3, 12);
            selection.open(0);
            assertEquals(i, selection.release((i % 3) * 100 + 50, (i / 3) * 100 + 50, 300, 400));
        }
    }
    @Test public void movingDoesNotCommitAndReleaseOnlyCommitsOnce() {
        PopupSelection selection = new PopupSelection(3, 12);
        selection.open(0);
        assertEquals(4, selection.hover(150, 150, 300, 400));
        assertEquals(4, selection.release(150, 150, 300, 400));
        assertEquals(-1, selection.release(150, 150, 300, 400));
    }
    @Test public void outsideAndCancelledGesturesInsertNothing() {
        PopupSelection selection = new PopupSelection(3, 12);
        selection.open(0); selection.hover(50, 50, 300, 400);
        assertEquals(-1, selection.release(-1, 50, 300, 400));
        selection.open(0); selection.cancel();
        assertEquals(-1, selection.release(50, 50, 300, 400));
    }
    @Test public void edgesEmptyCellsAndInvalidGeometryAreNotSelectable() {
        PopupSelection selection = new PopupSelection(4, 7);
        selection.open(0);
        assertEquals(-1, selection.hover(350, 150, 400, 200));
        assertEquals(-1, selection.hover(400, 50, 400, 200));
        assertEquals(-1, selection.hover(50, 200, 400, 200));
        assertEquals(-1, selection.hover(Float.NaN, 50, 400, 200));
        assertEquals(-1, selection.release(0, 0, 0, 0));
    }
}
