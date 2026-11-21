package com.vyperia.rpc;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

final class RpcMark extends Drawable {
    private final String icon;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);

    RpcMark(String icon, int color) {
        this.icon = icon;
        pen.setColor(color);
        pen.setStrokeWidth(1.7f);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override public void draw(Canvas canvas) {
        Rect area = getBounds();
        int save = canvas.save();
        canvas.translate(area.left, area.top);
        canvas.scale(area.width() / 24f, area.height() / 24f);
        switch (icon) {
            case "pulse":
                path(canvas, 2, 13, 6, 13, 9, 5, 13, 20, 17, 10, 19, 13, 22, 13);
                break;
            case "grid":
                for (int i = 0; i < 4; i++) {
                    int x = 3 + (i % 2) * 10, y = 3 + (i / 2) * 10;
                    canvas.drawRoundRect(x, y, x + 7, y + 7, 1.4f, 1.4f, pen);
                }
                break;
            case "link":
                canvas.rotate(-43, 12, 12);
                canvas.drawRoundRect(2.5f, 8, 11, 16, 3.6f, 3.6f, pen);
                canvas.drawRoundRect(13, 8, 21.5f, 16, 3.6f, 3.6f, pen);
                canvas.drawLine(8.5f, 12, 15.5f, 12, pen);
                break;
            default:
                path(canvas, 9, 6, 15, 12, 9, 18);
        }
        canvas.restoreToCount(save);
    }

    private void path(Canvas canvas, float... points) {
        Path target = new Path();
        target.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) target.lineTo(points[i], points[i + 1]);
        canvas.drawPath(target, pen);
    }

    @Override public void setAlpha(int alpha) { pen.setAlpha(alpha); }

    @Override public void setColorFilter(ColorFilter filter) { pen.setColorFilter(filter); }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
