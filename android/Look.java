package paw;

import android.animation.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.view.animation.PathInterpolator;

/** Shapes, touch feedback and motion shared by every screen. */
final class Look {
  // Positions in PocketArt. tests/illustrate.py owns the order.
  static final int LEDGER = 4, STATS = 5, PLUS = 6, WALLET = 7, INCOME = 12, SWAP = 14, PENCIL = 16,
      SEARCH = 17, SLIDERS = 18, DOWN = 19, RIGHT = 20, LEFT = 21, CLOSE = 22, ERASE = 23,
      CALENDAR = 24, PICTURE = 25, THEME = 26, GLOBE = 27, REPEAT = 28, IMPORT = 29, EXPORT = 30,
      HISTORY = 31, CLOUD = 32, INFO = 33, TRASH = 34, REFUND = 35, TAG = 36, CHECK = 37,
      HEALTH = 38, STUDY = 39, PHONE = 40, GIFT = 41, TRAVEL = 42, PET = 43, PAGE = 44;
  static final TimeInterpolator EASE = new PathInterpolator(.2f, 0f, 0f, 1f);

  private static final String[][] NAMED = {
    {"餐 饭 食 菜 咖啡 奶茶 外卖 零食 水果 Food Dining Coffee Groceries", "9"},
    {"交通 地铁 公交 打车 车 油 Transport Commute Taxi Fuel", "10"},
    {"旅 机票 酒店 Travel Trip Flight Hotel", "42"},
    {"购 衣 鞋 日用 数码 超市 Shop Clothes", "11"},
    {"居 家 房 租 水电 物业 Home Rent Bills", "13"},
    {"娱 影 游戏 音乐 会员 Fun Game Movie", "15"},
    {"医 药 健 美 Health Medical Gym Beauty", "38"},
    {"学 书 课 Study Book Education", "39"},
    {"话费 通讯 手机 网 Phone Mobile Internet", "40"},
    {"礼 红包 人情 Gift", "41"},
    {"宠 猫 狗 Pet Cat Dog", "43"},
    {"转账 换汇 Transfer", "14"},
  };

  static int category(String name) {
    for (String[] group : NAMED)
      for (String word : group[0].split(" ")) if (name.contains(word)) return Integer.parseInt(group[1]);
    return TAG;
  }

  /** One filled shape per theme. Sketch draws an uneven pencil edge, Minimal a hairline box. */
  static final class Surface extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float radius;
    private final boolean sketch;

    Surface(int color, float radius, int edgeColor, float width, boolean sketch) {
      fill.setColor(color);
      edge.setColor(edgeColor);
      edge.setStyle(Paint.Style.STROKE);
      edge.setStrokeWidth(width);
      edge.setStrokeCap(Paint.Cap.ROUND);
      this.radius = radius;
      this.sketch = sketch;
    }

    @Override protected void onBoundsChange(Rect b) {
      path.rewind();
      float inset = edge.getStrokeWidth() / 2, l = b.left + inset, t = b.top + inset,
          r = b.right - inset, m = b.bottom - inset, c = Math.min(radius, Math.min(r - l, m - t) / 2);
      if (!sketch) {
        path.addRoundRect(l, t, r, m, c, c, Path.Direction.CW);
        return;
      }
      // The same wobble for the same size, so a redraw never makes the edge jump.
      float w = edge.getStrokeWidth() * .8f, x = (l + r) / 2, y = (t + m) / 2;
      path.moveTo(l + c, t + w);
      path.quadTo(x - c, t - w * .4f, x, t + w * .5f);
      path.quadTo(x + c, t + w * 1.3f, r - c * 1.1f, t);
      path.quadTo(r - w, t + w, r, t + c * .95f);
      path.quadTo(r - w * 1.2f, y, r - w * .2f, m - c * 1.1f);
      path.quadTo(r, m - w, r - c, m - w * .3f);
      path.quadTo(x + c, m - w * 1.3f, x, m);
      path.quadTo(x - c, m + w * .2f, l + c * 1.15f, m - w * .6f);
      path.quadTo(l + w, m, l + w * .3f, m - c);
      path.quadTo(l + w * 1.3f, y, l, t + c);
      path.quadTo(l, t + w, l + c, t + w);
      path.close();
    }

    @Override public void draw(Canvas c) {
      c.drawPath(path, fill);
      if (edge.getStrokeWidth() > 0 && Color.alpha(edge.getColor()) > 0) c.drawPath(path, edge);
    }

    @Override public void getOutline(Outline out) {
      if (!getBounds().isEmpty()) out.setRoundRect(getBounds(), Math.min(radius, getBounds().height() / 2f));
    }

    @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { fill.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }

  /** The app mark: a receipt with ears, and one coin behind it. 128 unit grid. */
  static final class Mark extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int tile, sheet, coin;
    private final float corner;

    Mark(int tile, int sheet, int coin, float corner) {
      this.tile = tile;
      this.sheet = sheet;
      this.coin = coin;
      this.corner = corner;
      p.setStrokeJoin(Paint.Join.ROUND);
      p.setStrokeCap(Paint.Cap.ROUND);
    }

    static Path receipt() {
      Path s = new Path();
      s.moveTo(33, 42);
      s.lineTo(33, 24);
      s.quadTo(33, 18, 38, 21);
      s.lineTo(51, 30);
      s.lineTo(69, 30);
      s.lineTo(82, 21);
      s.quadTo(87, 18, 87, 24);
      s.lineTo(87, 96);
      s.lineTo(78, 105);
      s.lineTo(69, 96);
      s.lineTo(60, 105);
      s.lineTo(51, 96);
      s.lineTo(42, 105);
      s.lineTo(33, 96);
      s.close();
      return s;
    }

    @Override public void draw(Canvas c) {
      Rect b = getBounds();
      float k = Math.min(b.width(), b.height()) / 128f;
      c.save();
      c.translate(b.exactCenterX() - 64 * k, b.exactCenterY() - 64 * k);
      c.scale(k, k);
      p.setStyle(Paint.Style.FILL);
      p.setColor(tile);
      c.drawRoundRect(0, 0, 128, 128, corner, corner, p);
      p.setColor(coin);
      c.drawCircle(88, 86, 20, p);
      Path s = receipt();
      p.setColor(tile);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(12);
      c.drawPath(s, p);
      p.setStyle(Paint.Style.FILL_AND_STROKE);
      p.setStrokeWidth(2);
      p.setColor(sheet);
      c.drawPath(s, p);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(7.5f);
      p.setColor(tile);
      c.drawLine(47, 53, 73, 53, p);
      c.drawLine(47, 69, 61, 69, p);
      c.restore();
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }

  /** Ripple inside the view's own shape, and a small press on solid controls. */
  static void touch(View v, Drawable base, float radius, int tint, boolean sink) {
    GradientDrawable mask = new GradientDrawable();
    mask.setColor(Color.WHITE);
    mask.setCornerRadius(radius);
    v.setBackground(new RippleDrawable(ColorStateList.valueOf(tint & 0xffffff | 0x24000000), base, mask));
    if (!sink) return;
    StateListAnimator press = new StateListAnimator();
    press.addState(new int[] {android.R.attr.state_pressed}, scale(v, .965f, 90));
    press.addState(new int[0], scale(v, 1f, 180));
    v.setStateListAnimator(press);
  }

  private static Animator scale(View v, float to, int ms) {
    Animator a = ObjectAnimator.ofPropertyValuesHolder(
        v, PropertyValuesHolder.ofFloat(View.SCALE_X, to), PropertyValuesHolder.ofFloat(View.SCALE_Y, to));
    a.setDuration(ms);
    a.setInterpolator(EASE);
    return a;
  }

  /** The system animator setting scales every duration here, including to zero. */
  static void enter(View v, float x, float y) {
    if (!ValueAnimator.areAnimatorsEnabled()) return;
    // Start half visible. From nothing, a slow phone shows an empty page first.
    v.setAlpha(.5f);
    v.setTranslationX(x);
    v.setTranslationY(y);
    v.animate().alpha(1).translationX(0).translationY(0).setDuration(220).setInterpolator(EASE).start();
  }

  /** Slide a view open from zero height. The layout already has its final place. */
  static void unfold(View v, int height) {
    if (!ValueAnimator.areAnimatorsEnabled()) return;
    ViewGroup.LayoutParams lp = v.getLayoutParams();
    lp.height = 1;
    ValueAnimator a = ValueAnimator.ofInt(1, height);
    a.addUpdateListener(t -> {
      lp.height = (int) t.getAnimatedValue();
      v.setLayoutParams(lp);
    });
    a.addListener(new AnimatorListenerAdapter() {
      @Override public void onAnimationEnd(Animator done) {
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        v.setLayoutParams(lp);
      }
    });
    a.setDuration(240).setInterpolator(EASE);
    a.start();
  }

  private Look() {}
}
