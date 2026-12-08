package app.conpocket;

/** One layout model for drawn cells and final finger hit testing, including wide shortcuts. */
final class PopupSelection {
    private final int columns, count, rows;
    private final int[] cellRows, cellColumns, spans;
    private boolean active;
    PopupSelection(int columns, int count) { this(columns, singles(count)); }
    PopupSelection(int columns, int[] widths) {
        if (columns < 1 || widths.length < 1) throw new IllegalArgumentException("Empty popup");
        this.columns=columns;count=widths.length;spans=widths.clone();
        cellRows=new int[count];cellColumns=new int[count];
        int row=0,column=0;
        for(int i=0;i<count;i++) {
            if(spans[i]<1 || spans[i]>columns)throw new IllegalArgumentException("Invalid cell span");
            if(column+spans[i]>columns){row++;column=0;}
            cellRows[i]=row;cellColumns[i]=column;column+=spans[i];
        }
        rows=row+1;
    }
    private static int[] singles(int count) {
        if(count<1)throw new IllegalArgumentException("Empty popup");
        int[] widths=new int[count];java.util.Arrays.fill(widths,1);return widths;
    }
    int rows(){return rows;}
    int row(int index){return cellRows[index];}
    int column(int index){return cellColumns[index];}
    int span(int index){return spans[index];}
    void open(int initial) { active = true; }
    int hover(float x, float y, float width, float height) {
        if (!active || !Float.isFinite(x) || !Float.isFinite(y) || width <= 0 || height <= 0
                || x < 0 || y < 0 || x >= width || y >= height) return -1;
        int row=(int)(y*rows/height),column=(int)(x*columns/width);
        for(int i=0;i<count;i++)if(cellRows[i]==row && column>=cellColumns[i] && column<cellColumns[i]+spans[i])return i;
        return -1;
    }
    int release(float x, float y, float width, float height) {
        int selected = hover(x, y, width, height);active = false;return selected;
    }
    void cancel() { active = false; }
}
