package tr.rx300.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

/**
 * Ekranın en solundaki sabit gezinme çubuğu (sadece ikonlar, yazı yok):
 * Ev, İş, Lexus (ana harita ekranı), Park, Uygulamalar.
 */
final class LeftBar extends LinearLayout {
    static final int WIDTH_DP = 76;
    static final int HOME = 0, WORK = 1, LEXUS = 2, PARK = 3, APPS = 4;

    private final Activity act;
    private final int active;
    private final Paint divPaint = new Paint();

    private LeftBar(Activity a, int active) {
        super(a);
        this.act = a;
        this.active = active;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setBackgroundColor(Theme.BG1);
        setWillNotDraw(false);

        int padV = dp(10);
        setPadding(0, padV, 0, padV);

        String[] desc = {"Ev", "İş", "Ana ekran", "Park", "Uygulamalar"};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            IconBtn btn = new IconBtn(a, idx, idx == active);
            btn.setContentDescription(desc[i]);
            btn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    handleClick(idx);
                }
            });
            if (idx == HOME || idx == WORK) {
                btn.setOnLongClickListener(new OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        if (act instanceof MainActivity) {
                            ((MainActivity) act).places.saveFromClipboard(idx == HOME ? "ev" : "is");
                            return true;
                        }
                        return false;
                    }
                });
            } else if (idx == PARK) {
                btn.setOnLongClickListener(new OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        act.startActivity(new Intent(act, FuelActivity.class));
                        act.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                        if (!(act instanceof MainActivity)) act.finish();
                        return true;
                    }
                });
            }
            addView(btn, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        }
    }

    /** Verilen içeriğin soluna sabit LeftBar ekler ve yeni kök görünümü döndürür. */
    static View wrap(Activity a, View content, int active) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int w = Math.round(WIDTH_DP * a.getResources().getDisplayMetrics().density);
        row.addView(new LeftBar(a, active), new LinearLayout.LayoutParams(w, LayoutParams.MATCH_PARENT));
        row.addView(content, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        return row;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float d = getResources().getDisplayMetrics().density;
        divPaint.setColor(Theme.STROKE);
        divPaint.setStrokeWidth(Math.max(1f, d));
        float x = getWidth() - Math.max(1f, d) * 0.5f;
        c.drawLine(x, 0, x, getHeight(), divPaint);
    }

    private void handleClick(int idx) {
        switch (idx) {
            case HOME:
            case WORK:
                String key = idx == HOME ? "ev" : "is";
                if (act instanceof MainActivity) {
                    ((MainActivity) act).nav.goTo(key);
                } else {
                    goHome(key);
                }
                break;
            case LEXUS:
                if (!(act instanceof MainActivity)) {
                    goHome(null);
                }
                break;
            case PARK:
                if (!(act instanceof ParkActivity)) {
                    act.startActivity(new Intent(act, ParkActivity.class));
                    act.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    if (!(act instanceof MainActivity)) act.finish();
                }
                break;
            case APPS:
                if (!(act instanceof AppsActivity)) {
                    act.startActivity(new Intent(act, AppsActivity.class));
                    act.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    if (!(act instanceof MainActivity)) act.finish();
                }
                break;
        }
    }

    private void goHome(String navKey) {
        Intent i = new Intent(act, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (navKey != null) i.putExtra("nav_key", navKey);
        act.startActivity(i);
        act.finish();
        act.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private static final class IconBtn extends View {
        private final int kind;
        private final boolean isActive;
        private boolean pressed;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();

        IconBtn(Activity a, int kind, boolean isActive) {
            super(a);
            this.kind = kind;
            this.isActive = isActive;
            setClickable(true);
            setLongClickable(kind == HOME || kind == WORK || kind == PARK);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                pressed = true;
                invalidate();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                pressed = false;
                invalidate();
            }
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float w = getWidth(), h = getHeight();
            float cx = w * 0.5f, cy = h * 0.5f;

            if (isActive || pressed) {
                float padX = 8 * d, padY = Math.max(6 * d, (h - 56 * d) * 0.5f);
                rf.set(padX, padY, w - padX, h - padY);
                p.setStyle(Paint.Style.FILL);
                p.setColor(pressed ? Theme.GLASS_PRESSED : 0x223B82F6);
                c.drawRoundRect(rf, 14 * d, 14 * d, p);
            }
            if (isActive) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Theme.ACC);
                float barH = Math.min(34 * d, h * 0.42f);
                rf.set(0, cy - barH * 0.5f, 3.5f * d, cy + barH * 0.5f);
                c.drawRoundRect(rf, 2 * d, 2 * d, p);
            }

            int fg = isActive ? 0xFFFFFFFF : Theme.TXT2;
            float u = Math.min(w, h) / 48f;
            u = Math.min(u, 1.35f * d);
            drawIcon(c, cx, cy, u, fg);
        }

        private void drawIcon(Canvas c, float x, float y, float u, int fg) {
            p.setColor(fg);
            p.setStyle(Paint.Style.FILL);
            switch (kind) {
                case HOME:
                    path.reset();
                    path.moveTo(x, y - 12 * u);
                    path.lineTo(x + 13 * u, y - 0.5f * u);
                    path.lineTo(x + 9.5f * u, y - 0.5f * u);
                    path.lineTo(x + 9.5f * u, y + 11 * u);
                    path.lineTo(x + 3 * u, y + 11 * u);
                    path.lineTo(x + 3 * u, y + 3.5f * u);
                    path.lineTo(x - 3 * u, y + 3.5f * u);
                    path.lineTo(x - 3 * u, y + 11 * u);
                    path.lineTo(x - 9.5f * u, y + 11 * u);
                    path.lineTo(x - 9.5f * u, y - 0.5f * u);
                    path.lineTo(x - 13 * u, y - 0.5f * u);
                    path.close();
                    c.drawPath(path, p);
                    break;

                case WORK:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.4f * u);
                    rf.set(x - 5 * u, y - 11 * u, x + 5 * u, y - 5 * u);
                    c.drawRoundRect(rf, 2 * u, 2 * u, p);
                    p.setStyle(Paint.Style.FILL);
                    rf.set(x - 12 * u, y - 6 * u, x + 12 * u, y + 10.5f * u);
                    c.drawRoundRect(rf, 3 * u, 3 * u, p);
                    p.setColor(Theme.BG1);
                    c.drawRect(x - 12 * u, y + 0.2f * u, x + 12 * u, y + 2.0f * u, p);
                    p.setColor(fg);
                    rf.set(x - 2.2f * u, y - 0.8f * u, x + 2.2f * u, y + 3.4f * u);
                    c.drawRoundRect(rf, 1 * u, 1 * u, p);
                    break;

                case LEXUS:
                    // Gerçek oranlı Lexus amblemi: dış-iç oval halka + eğimli dolgulu L
                    float rx = 18.0f * u, ry = 12.6f * u;
                    float irx = 15.1f * u, iry = 10.1f * u;
                    p.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.setFillType(Path.FillType.EVEN_ODD);
                    rf.set(x - rx, y - ry, x + rx, y + ry);
                    path.addOval(rf, Path.Direction.CW);
                    rf.set(x - irx, y - iry, x + irx, y + iry);
                    path.addOval(rf, Path.Direction.CW);
                    c.drawPath(path, p);

                    // İkonik eğimli dolgulu L
                    path.reset();
                    path.setFillType(Path.FillType.WINDING);
                    path.moveTo(x + 4.4f * u, y - 10.2f * u);
                    path.cubicTo(
                            x + 1.2f * u, y - 4.8f * u,
                            x - 3.6f * u, y + 1.2f * u,
                            x - 5.6f * u, y + 4.2f * u
                    );
                    path.quadTo(x - 6.3f * u, y + 5.1f * u, x - 4.6f * u, y + 5.1f * u);
                    path.lineTo(x + 12.2f * u, y + 5.1f * u);
                    path.quadTo(x + 10.8f * u, y + 7.5f * u, x + 8.6f * u, y + 7.7f * u);
                    path.lineTo(x - 6.8f * u, y + 7.7f * u);
                    path.cubicTo(
                            x - 10.6f * u, y + 7.7f * u,
                            x - 11.4f * u, y + 5.2f * u,
                            x - 9.2f * u, y + 2.4f * u
                    );
                    path.cubicTo(
                            x - 5.4f * u, y - 2.6f * u,
                            x - 0.6f * u, y - 8.2f * u,
                            x + 1.2f * u, y - 10.4f * u
                    );
                    path.close();
                    c.drawPath(path, p);
                    path.setFillType(Path.FillType.WINDING);
                    break;

                case PARK:
                    // P otopark işareti (yuvarlatılmış kare çerçeve + P)
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2.2f * u);
                    rf.set(x - 11.5f * u, y - 11.5f * u, x + 11.5f * u, y + 11.5f * u);
                    c.drawRoundRect(rf, 4.5f * u, 4.5f * u, p);
                    p.setStyle(Paint.Style.FILL);
                    // Geometrik P
                    c.drawRect(x - 4.5f * u, y - 6.8f * u, x - 1.5f * u, y + 7.0f * u, p);
                    rf.set(x - 4.5f * u, y - 6.8f * u, x + 5.5f * u, y + 1.4f * u);
                    c.drawRoundRect(rf, 4.1f * u, 4.1f * u, p);
                    p.setColor(Theme.BG1);
                    rf.set(x - 1.5f * u, y - 4.3f * u, x + 2.7f * u, y - 1.1f * u);
                    c.drawRoundRect(rf, 1.6f * u, 1.6f * u, p);
                    break;

                case APPS:
                    // 2x2 uygulama ızgarası
                    float s = 9.0f * u, gap = 3.2f * u;
                    for (int r = 0; r < 2; r++) {
                        for (int col = 0; col < 2; col++) {
                            float lx = x - s - gap * 0.5f + col * (s + gap);
                            float ty = y - s - gap * 0.5f + r * (s + gap);
                            rf.set(lx, ty, lx + s, ty + s);
                            c.drawRoundRect(rf, 2.5f * u, 2.5f * u, p);
                        }
                    }
                    break;
            }
        }
    }
}
