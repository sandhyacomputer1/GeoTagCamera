package com.sandhyasofttech.geotagcamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.core.content.ContextCompat;

public class GridOverlayView extends View {

    private final Paint paint = new Paint();

    public GridOverlayView(Context context) {
        super(context);
        paint.setColor(ContextCompat.getColor(context, R.color.gt_white));
        paint.setAlpha(110);
        paint.setStrokeWidth(getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (int i = 1; i <= 2; i++) {
            float x = getWidth() * i / 3f;
            float y = getHeight() * i / 3f;
            canvas.drawLine(x, 0, x, getHeight(), paint);
            canvas.drawLine(0, y, getWidth(), y, paint);
        }
    }
}