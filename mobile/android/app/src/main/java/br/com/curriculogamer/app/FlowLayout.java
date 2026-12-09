package br.com.curriculogamer.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

final class FlowLayout extends ViewGroup {
    private final int gap;

    FlowLayout(Context context, int gap) {
        super(context);
        this.gap = gap;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int mode = MeasureSpec.getMode(widthSpec);
        int available = mode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : MeasureSpec.getSize(widthSpec);
        int[] size = arrange(available, false);
        setMeasuredDimension(resolveSize(size[0], widthSpec), resolveSize(size[1], heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        arrange(right - left, true);
    }

    private int[] arrange(int available, boolean layout) {
        int x = 0;
        int y = 0;
        int rowHeight = 0;
        int width = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            if (!layout) {
                child.measure(MeasureSpec.makeMeasureSpec(available, available == Integer.MAX_VALUE
                    ? MeasureSpec.UNSPECIFIED : MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
            }
            int childWidth = child.getMeasuredWidth();
            int childHeight = child.getMeasuredHeight();
            if (x > 0 && x + gap + childWidth > available) {
                x = 0;
                y += rowHeight + gap;
                rowHeight = 0;
            }
            if (x > 0) x += gap;
            if (layout) child.layout(x, y, x + childWidth, y + childHeight);
            x += childWidth;
            rowHeight = Math.max(rowHeight, childHeight);
            width = Math.max(width, x);
        }
        return new int[]{width, y + rowHeight};
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
}
