/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.database.DataSetObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Looper;
import android.os.Parcelable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.EmuDetector;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.GenericProvider;
import org.telegram.messenger.Intro;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.ThemeColors;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Components.BottomPagesView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.SimpleThemeDescription;
import org.telegram.ui.Components.voip.CellFlickerDrawable;

import java.util.ArrayList;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;
import javax.microedition.khronos.opengles.GL10;

public class IntroActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private final static int ICON_WIDTH_DP = 200, ICON_HEIGHT_DP = 150;
    private final static int COOKIE_COLOR = 0xFFCDC0AE, COOKIE_PLANE_COLOR = 0xFF1F1C17;
    private final static int COOKIE_LOBES = 8;

    // The logo is drawn by this view above the GL texture view: dark disc, cookie (only the cookie spins) and a static plane.
    // The native renderer gets empty textures for the sphere and the plane, so it no longer draws a spinning logo itself.
    private static class CookieLogoView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path planePath = createPlanePath();
        private float cookieRotation;
        private ValueAnimator spinAnimator;

        CookieLogoView(Context context) {
            super(context);
        }

        void startSpin() {
            if (spinAnimator != null) {
                spinAnimator.cancel();
            }
            spinAnimator = ValueAnimator.ofFloat(0f, 360f);
            spinAnimator.setDuration(12000);
            spinAnimator.setRepeatCount(ValueAnimator.INFINITE);
            spinAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
            spinAnimator.addUpdateListener(a -> {
                cookieRotation = (float) a.getAnimatedValue();
                invalidate();
            });
            spinAnimator.start();
        }

        // paper plane traced from the reference icon; coordinates are in units of the cookie diameter, relative to the cookie center
        private static final float[] PLANE = {0.2179f, -0.2335f, 0.2143f, -0.2333f, 0.2108f, -0.2314f, 0.2073f, -0.2301f, 0.2038f, -0.2288f, 0.2004f, -0.2273f, 0.1970f, -0.2258f, 0.1936f, -0.2244f, 0.1902f, -0.2229f, 0.1868f, -0.2215f, 0.1834f, -0.2201f, 0.1799f, -0.2187f, 0.1765f, -0.2173f, 0.1731f, -0.2159f, 0.1697f, -0.2145f, 0.1662f, -0.2131f, 0.1628f, -0.2117f, 0.1594f, -0.2102f, 0.1560f, -0.2088f, 0.1526f, -0.2074f, 0.1491f, -0.2061f, 0.1457f, -0.2047f, 0.1423f, -0.2033f, 0.1389f, -0.2017f, 0.1355f, -0.2003f, 0.1321f, -0.1989f, 0.1286f, -0.1976f, 0.1251f, -0.1963f, 0.1216f, -0.1950f, 0.1180f, -0.1940f, 0.1146f, -0.1926f, 0.1112f, -0.1912f, 0.1080f, -0.1893f, 0.1046f, -0.1879f, 0.1011f, -0.1865f, 0.0975f, -0.1855f, 0.0941f, -0.1841f, 0.0907f, -0.1827f, 0.0874f, -0.1809f, 0.0840f, -0.1795f, 0.0806f, -0.1781f, 0.0770f, -0.1770f, 0.0736f, -0.1756f, 0.0702f, -0.1742f, 0.0669f, -0.1724f, 0.0635f, -0.1711f, 0.0600f, -0.1697f, 0.0564f, -0.1688f, 0.0529f, -0.1675f, 0.0495f, -0.1661f, 0.0462f, -0.1643f, 0.0428f, -0.1629f, 0.0394f, -0.1614f, 0.0360f, -0.1600f, 0.0326f, -0.1586f, 0.0291f, -0.1572f, 0.0257f, -0.1558f, 0.0223f, -0.1544f, 0.0189f, -0.1529f, 0.0155f, -0.1515f, 0.0120f, -0.1501f, 0.0086f, -0.1487f, 0.0052f, -0.1472f, 0.0018f, -0.1459f, -0.0017f, -0.1446f, -0.0053f, -0.1437f, -0.0088f, -0.1423f, -0.0122f, -0.1409f, -0.0154f, -0.1389f, -0.0188f, -0.1375f, -0.0222f, -0.1361f, -0.0259f, -0.1353f, -0.0293f, -0.1339f, -0.0327f, -0.1325f, -0.0359f, -0.1305f, -0.0393f, -0.1291f, -0.0428f, -0.1276f, -0.0464f, -0.1267f, -0.0499f, -0.1254f, -0.0533f, -0.1241f, -0.0567f, -0.1226f, -0.0601f, -0.1212f, -0.0635f, -0.1197f, -0.0669f, -0.1183f, -0.0704f, -0.1169f, -0.0738f, -0.1155f, -0.0772f, -0.1141f, -0.0806f, -0.1127f, -0.0840f, -0.1112f, -0.0875f, -0.1098f, -0.0909f, -0.1084f, -0.0943f, -0.1070f, -0.0977f, -0.1055f, -0.1011f, -0.1041f, -0.1046f, -0.1028f, -0.1081f, -0.1017f, -0.1115f, -0.1002f, -0.1150f, -0.0988f, -0.1182f, -0.0970f, -0.1217f, -0.0956f, -0.1251f, -0.0942f, -0.1287f, -0.0933f, -0.1321f, -0.0918f, -0.1355f, -0.0904f, -0.1387f, -0.0885f, -0.1422f, -0.0871f, -0.1456f, -0.0857f, -0.1492f, -0.0848f, -0.1527f, -0.0834f, -0.1561f, -0.0820f, -0.1593f, -0.0800f, -0.1627f, -0.0786f, -0.1661f, -0.0772f, -0.1697f, -0.0763f, -0.1732f, -0.0750f, -0.1767f, -0.0738f, -0.1801f, -0.0724f, -0.1835f, -0.0710f, -0.1870f, -0.0696f, -0.1904f, -0.0680f, -0.1938f, -0.0666f, -0.1972f, -0.0652f, -0.2006f, -0.0638f, -0.2041f, -0.0624f, -0.2075f, -0.0610f, -0.2109f, -0.0596f, -0.2143f, -0.0582f, -0.2178f, -0.0568f, -0.2212f, -0.0553f, -0.2246f, -0.0539f, -0.2280f, -0.0525f, -0.2315f, -0.0512f, -0.2349f, -0.0498f, -0.2383f, -0.0484f, -0.2417f, -0.0468f, -0.2451f, -0.0454f, -0.2485f, -0.0440f, -0.2520f, -0.0428f, -0.2555f, -0.0414f, -0.2589f, -0.0400f, -0.2622f, -0.0383f, -0.2656f, -0.0369f, -0.2690f, -0.0355f, -0.2729f, -0.0349f, -0.2760f, -0.0330f, -0.2791f, -0.0311f, -0.2823f, -0.0285f, -0.2842f, -0.0255f, -0.2862f, -0.0225f, -0.2871f, -0.0185f, -0.2876f, -0.0149f, -0.2881f, -0.0113f, -0.2883f, -0.0073f, -0.2873f, -0.0039f, -0.2862f, -0.0006f, -0.2839f, 0.0030f, -0.2812f, 0.0054f, -0.2786f, 0.0078f, -0.2747f, 0.0091f, -0.2714f, 0.0107f, -0.2680f, 0.0123f, -0.2645f, 0.0135f, -0.2611f, 0.0150f, -0.2578f, 0.0165f, -0.2545f, 0.0183f, -0.2511f, 0.0198f, -0.2478f, 0.0214f, -0.2444f, 0.0229f, -0.2410f, 0.0243f, -0.2376f, 0.0258f, -0.2341f, 0.0271f, -0.2307f, 0.0286f, -0.2273f, 0.0300f, -0.2239f, 0.0315f, -0.2205f, 0.0330f, -0.2172f, 0.0346f, -0.2139f, 0.0364f, -0.2105f, 0.0378f, -0.2071f, 0.0392f, -0.2034f, 0.0400f, -0.2000f, 0.0414f, -0.1965f, 0.0428f, -0.1933f, 0.0446f, -0.1899f, 0.0462f, -0.1866f, 0.0478f, -0.1833f, 0.0494f, -0.1799f, 0.0510f, -0.1766f, 0.0526f, -0.1733f, 0.0544f, -0.1699f, 0.0558f, -0.1664f, 0.0572f, -0.1628f, 0.0580f, -0.1593f, 0.0594f, -0.1559f, 0.0608f, -0.1522f, 0.0622f, -0.1494f, 0.0643f, -0.1465f, 0.0664f, -0.1441f, 0.0690f, -0.1423f, 0.0720f, -0.1404f, 0.0750f, -0.1398f, 0.0790f, -0.1384f, 0.0824f, -0.1371f, 0.0859f, -0.1356f, 0.0893f, -0.1342f, 0.0927f, -0.1328f, 0.0961f, -0.1315f, 0.0996f, -0.1303f, 0.1031f, -0.1290f, 0.1066f, -0.1279f, 0.1101f, -0.1267f, 0.1136f, -0.1255f, 0.1171f, -0.1242f, 0.1206f, -0.1230f, 0.1241f, -0.1218f, 0.1276f, -0.1207f, 0.1312f, -0.1194f, 0.1347f, -0.1182f, 0.1381f, -0.1168f, 0.1416f, -0.1155f, 0.1450f, -0.1141f, 0.1485f, -0.1126f, 0.1518f, -0.1112f, 0.1553f, -0.1099f, 0.1587f, -0.1087f, 0.1623f, -0.1074f, 0.1658f, -0.1062f, 0.1692f, -0.1051f, 0.1728f, -0.1038f, 0.1763f, -0.1026f, 0.1798f, -0.1015f, 0.1833f, -0.1001f, 0.1868f, -0.0988f, 0.1902f, -0.0973f, 0.1936f, -0.0959f, 0.1970f, -0.0945f, 0.2005f, -0.0931f, 0.2039f, -0.0918f, 0.2074f, -0.0906f, 0.2108f, -0.0894f, 0.2144f, -0.0882f, 0.2179f, -0.0871f, 0.2214f, -0.0867f, 0.2253f, -0.0848f, 0.2285f, -0.0830f, 0.2317f, -0.0801f, 0.2351f, -0.0771f, 0.2371f, -0.0740f, 0.2391f, -0.0702f, 0.2403f, -0.0665f, 0.2407f, -0.0629f, 0.2411f, -0.0586f, 0.2406f, -0.0550f, 0.2395f, -0.0515f, 0.2384f, -0.0481f, 0.2363f, -0.0453f, 0.2338f, -0.0426f, 0.2313f, -0.0410f, 0.2276f, -0.0385f, 0.2246f, -0.0361f, 0.2216f, -0.0333f, 0.2188f, -0.0309f, 0.2158f, -0.0285f, 0.2128f, -0.0265f, 0.2096f, -0.0241f, 0.2066f, -0.0217f, 0.2036f, -0.0190f, 0.2007f, -0.0164f, 0.1977f, -0.0139f, 0.1948f, -0.0112f, 0.1919f, -0.0088f, 0.1889f, -0.0064f, 0.1859f, -0.0042f, 0.1828f, -0.0018f, 0.1797f, 0.0006f, 0.1767f, 0.0031f, 0.1738f, 0.0057f, 0.1708f, 0.0082f, 0.1679f, 0.0108f, 0.1649f, 0.0133f, 0.1620f, 0.0159f, 0.1590f, 0.0185f, 0.1561f, 0.0210f, 0.1531f, 0.0234f, 0.1501f, 0.0254f, 0.1469f, 0.0278f, 0.1439f, 0.0302f, 0.1409f, 0.0326f, 0.1366f, 0.0354f, 0.1351f, 0.0382f, 0.1335f, 0.0415f, 0.1337f, 0.0446f, 0.1346f, 0.0477f, 0.1356f, 0.0510f, 0.1385f, 0.0542f, 0.1406f, 0.0573f, 0.1427f, 0.0603f, 0.1451f, 0.0634f, 0.1474f, 0.0664f, 0.1497f, 0.0695f, 0.1521f, 0.0726f, 0.1542f, 0.0757f, 0.1563f, 0.0790f, 0.1581f, 0.0821f, 0.1603f, 0.0852f, 0.1624f, 0.0883f, 0.1647f, 0.0913f, 0.1670f, 0.0944f, 0.1692f, 0.0975f, 0.1715f, 0.1005f, 0.1738f, 0.1036f, 0.1760f, 0.1066f, 0.1784f, 0.1097f, 0.1806f, 0.1128f, 0.1827f, 0.1161f, 0.1845f, 0.1192f, 0.1867f, 0.1223f, 0.1888f, 0.1254f, 0.1912f, 0.1285f, 0.1933f, 0.1316f, 0.1954f, 0.1345f, 0.1982f, 0.1380f, 0.1993f, 0.1416f, 0.2004f, 0.1462f, 0.2005f, 0.1498f, 0.1999f, 0.1535f, 0.1992f, 0.1571f, 0.1975f, 0.1600f, 0.1954f, 0.1628f, 0.1932f, 0.1655f, 0.1902f, 0.1671f, 0.1870f, 0.1688f, 0.1838f, 0.1690f, 0.1798f, 0.1699f, 0.1761f, 0.1707f, 0.1725f, 0.1715f, 0.1688f, 0.1723f, 0.1651f, 0.1731f, 0.1614f, 0.1741f, 0.1579f, 0.1747f, 0.1541f, 0.1753f, 0.1503f, 0.1753f, 0.1463f, 0.1759f, 0.1426f, 0.1765f, 0.1388f, 0.1775f, 0.1352f, 0.1783f, 0.1315f, 0.1791f, 0.1279f, 0.1799f, 0.1242f, 0.1807f, 0.1205f, 0.1815f, 0.1168f, 0.1825f, 0.1133f, 0.1831f, 0.1095f, 0.1837f, 0.1057f, 0.1837f, 0.1017f, 0.1843f, 0.0980f, 0.1849f, 0.0942f, 0.1859f, 0.0906f, 0.1867f, 0.0870f, 0.1875f, 0.0833f, 0.1883f, 0.0796f, 0.1891f, 0.0759f, 0.1899f, 0.0723f, 0.1909f, 0.0687f, 0.1915f, 0.0649f, 0.1921f, 0.0611f, 0.1921f, 0.0571f, 0.1927f, 0.0534f, 0.1933f, 0.0496f, 0.1943f, 0.0460f, 0.1951f, 0.0424f, 0.1959f, 0.0387f, 0.1967f, 0.0350f, 0.1975f, 0.0313f, 0.1983f, 0.0277f, 0.1991f, 0.0240f, 0.1999f, 0.0203f, 0.2006f, 0.0166f, 0.2014f, 0.0129f, 0.2021f, 0.0092f, 0.2027f, 0.0055f, 0.2032f, 0.0016f, 0.2038f, -0.0021f, 0.2044f, -0.0059f, 0.2051f, -0.0096f, 0.2059f, -0.0133f, 0.2066f, -0.0170f, 0.2075f, -0.0206f, 0.2083f, -0.0243f, 0.2091f, -0.0280f, 0.2100f, -0.0316f, 0.2107f, -0.0353f, 0.2114f, -0.0390f, 0.2117f, -0.0429f, 0.2123f, -0.0467f, 0.2129f, -0.0504f, 0.2136f, -0.0542f, 0.2143f, -0.0579f, 0.2150f, -0.0616f, 0.2159f, -0.0652f, 0.2167f, -0.0689f, 0.2175f, -0.0726f, 0.2183f, -0.0762f, 0.2191f, -0.0799f, 0.2199f, -0.0836f, 0.2209f, -0.0872f, 0.2215f, -0.0909f, 0.2221f, -0.0947f, 0.2221f, -0.0987f, 0.2227f, -0.1025f, 0.2233f, -0.1062f, 0.2243f, -0.1098f, 0.2251f, -0.1135f, 0.2259f, -0.1172f, 0.2267f, -0.1208f, 0.2275f, -0.1245f, 0.2283f, -0.1282f, 0.2293f, -0.1318f, 0.2299f, -0.1355f, 0.2305f, -0.1393f, 0.2305f, -0.1433f, 0.2311f, -0.1471f, 0.2317f, -0.1508f, 0.2327f, -0.1544f, 0.2335f, -0.1581f, 0.2343f, -0.1618f, 0.2351f, -0.1654f, 0.2359f, -0.1691f, 0.2367f, -0.1728f, 0.2375f, -0.1764f, 0.2383f, -0.1801f, 0.2391f, -0.1838f, 0.2398f, -0.1875f, 0.2405f, -0.1913f, 0.2411f, -0.1950f, 0.2417f, -0.1987f, 0.2422f, -0.2026f, 0.2426f, -0.2064f, 0.2438f, -0.2106f, 0.2431f, -0.2142f, 0.2424f, -0.2178f, 0.2404f, -0.2213f, 0.2380f, -0.2241f, 0.2357f, -0.2269f, 0.2323f, -0.2295f, 0.2289f, -0.2311f, 0.2256f, -0.2327f, 0.2215f, -0.2337f, 0.2179f, -0.2335f};

        private static Path createPlanePath() {
            Path p = new Path();
            p.moveTo(PLANE[0], PLANE[1]);
            for (int i = 2; i + 5 < PLANE.length; i += 6) {
                p.cubicTo(PLANE[i], PLANE[i + 1], PLANE[i + 2], PLANE[i + 3], PLANE[i + 4], PLANE[i + 5]);
            }
            p.close();
            return p;
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (spinAnimator != null) {
                spinAnimator.cancel();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float size = Math.min(getWidth(), getHeight());
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = size / 2f;

            paint.setColor(COOKIE_PLANE_COLOR);
            canvas.drawCircle(cx, cy, r, paint);

            float cr = r * 0.81f;
            float lobeR = cr * 0.32f, lobeDist = cr - lobeR;
            paint.setColor(COOKIE_COLOR);
            canvas.save();
            canvas.rotate(cookieRotation, cx, cy);
            canvas.drawCircle(cx, cy, cr * 0.74f, paint);
            for (int i = 0; i < COOKIE_LOBES; i++) {
                double a = Math.PI * 2 * i / COOKIE_LOBES;
                canvas.drawCircle(cx + (float) Math.cos(a) * lobeDist, cy + (float) Math.sin(a) * lobeDist, lobeR, paint);
            }
            canvas.restore();

            paint.setColor(COOKIE_PLANE_COLOR);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(cr * 2f, cr * 2f);
            canvas.drawPath(planePath, paint);
            canvas.restore();
        }
    }

    private CookieLogoView cookieLogoView;

    private final Object pagerHeaderTag = new Object(),
            pagerMessageTag = new Object();

    private final int currentAccount = UserConfig.selectedAccount;

    private ViewPager viewPager;
    private BottomPagesView bottomPages;
    private TextView switchLanguageTextView;
    private GradientDrawable startMessagingButtonBackground;
    private TextView startMessagingButton;
    private FrameLayout frameLayout2;
    private FrameLayout frameContainerView;

    private RLottieDrawable darkThemeDrawable;

    private int lastPage = 0;
    private boolean justCreated = false;
    private boolean startPressed = false;
    private CharSequence[] titles;
    private String[] messages;
    private int currentViewPagerPage;
    private EGLThread eglThread;
    private long currentDate;
    private boolean justEndDragging;
    private boolean dragging;
    private int startDragX;

    private LocaleController.LocaleInfo localeInfo;

    private boolean destroyed;

    private boolean isOnLogout;

    @Override
    public boolean onFragmentCreate() {
        MessagesController.getGlobalMainSettings().edit().putLong("intro_crashed_time", System.currentTimeMillis()).apply();

        titles = new CharSequence[]{
                null,
                LocaleController.getString(R.string.Page2Title),
                LocaleController.getString(R.string.Page3Title),
                LocaleController.getString(R.string.Page5Title),
                LocaleController.getString(R.string.Page4Title),
                LocaleController.getString(R.string.Page6Title)
        };
        messages = new String[]{
                LocaleController.getString(R.string.Page1Message),
                LocaleController.getString(R.string.Page2Message),
                LocaleController.getString(R.string.Page3Message),
                LocaleController.getString(R.string.Page5Message),
                LocaleController.getString(R.string.Page4Message),
                LocaleController.getString(R.string.Page6Message)
        };
        return true;
    }

    @Override
    public View createView(Context context) {
        // first page title is plain text now (was a vector "Telegram" logo), so it can be "materialgram"
        titles[0] = LocaleController.getString(R.string.Page1Title);


        actionBar.setAddToContainer(false);

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);

        RLottieImageView themeIconView = new RLottieImageView(context);
        FrameLayout themeFrameLayout = new FrameLayout(context);
        themeFrameLayout.addView(themeIconView, LayoutHelper.createFrame(28, 28, Gravity.CENTER));

        int themeMargin = 4;
        frameContainerView = new FrameLayout(context) {

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);

                int oneFourth = (bottom - top) / 4;

                int y = (oneFourth * 3 - dp(275)) / 2;
                frameLayout2.layout(0, y, frameLayout2.getMeasuredWidth(), y + frameLayout2.getMeasuredHeight());
                y += dp(ICON_HEIGHT_DP);
                y += dp(122 + 17);
                int x = (getMeasuredWidth() - bottomPages.getMeasuredWidth()) / 2;
                bottomPages.layout(x, y, x + bottomPages.getMeasuredWidth(), y + bottomPages.getMeasuredHeight());
                viewPager.layout(0, 0, viewPager.getMeasuredWidth(), viewPager.getMeasuredHeight());

                y = oneFourth * 3 + (oneFourth - startMessagingButton.getMeasuredHeight()) / 2;
                x = (getMeasuredWidth() - startMessagingButton.getMeasuredWidth()) / 2;
                startMessagingButton.layout(x, y, x + startMessagingButton.getMeasuredWidth(), y + startMessagingButton.getMeasuredHeight());
                y -= dp(30);
                x = (getMeasuredWidth() - switchLanguageTextView.getMeasuredWidth()) / 2;
                switchLanguageTextView.layout(x, y - switchLanguageTextView.getMeasuredHeight(), x + switchLanguageTextView.getMeasuredWidth(), y);

                MarginLayoutParams marginLayoutParams = (MarginLayoutParams) themeFrameLayout.getLayoutParams();
                int newTopMargin = dp(themeMargin) + (AndroidUtilities.isTablet() ? 0 : AndroidUtilities.statusBarHeight);
                if (marginLayoutParams.topMargin != newTopMargin) {
                    marginLayoutParams.topMargin = newTopMargin;
                    themeFrameLayout.requestLayout();
                }
            }
        };
        scrollView.addView(frameContainerView, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));

        darkThemeDrawable = new RLottieDrawable(R.raw.sun, dp(28), dp(28), true, null);
        darkThemeDrawable.setPlayInDirectionOfCustomEndFrame(true);
        darkThemeDrawable.beginApplyLayerColors();
        darkThemeDrawable.commitApplyLayerColors();

        darkThemeDrawable.setCustomEndFrame(Theme.getCurrentTheme().isDark() ? darkThemeDrawable.getFramesCount() - 1 : 0);
        darkThemeDrawable.setCurrentFrame(Theme.getCurrentTheme().isDark() ? darkThemeDrawable.getFramesCount() - 1 : 0, false);
        themeIconView.setContentDescription(LocaleController.getString(Theme.getCurrentTheme().isDark() ? R.string.AccDescrSwitchToDayTheme : R.string.AccDescrSwitchToNightTheme));

        themeIconView.setAnimation(darkThemeDrawable);
        themeFrameLayout.setOnClickListener(v -> {
            if (DialogsActivity.switchingTheme) return;
            DialogsActivity.switchingTheme = true;

            // TODO: Generify this part, currently it's a clone of another theme switch toggle
            String dayThemeName = "Blue";
            String nightThemeName = "Night";

            Theme.ThemeInfo themeInfo;
            boolean toDark;
            if (toDark = !Theme.isCurrentThemeDark()) {
                themeInfo = Theme.getTheme(nightThemeName);
            } else {
                themeInfo = Theme.getTheme(dayThemeName);
            }

            Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE;
            Theme.saveAutoNightThemeConfig();
            Theme.cancelAutoNightThemeCallbacks();

            darkThemeDrawable.setCustomEndFrame(toDark ? darkThemeDrawable.getFramesCount() - 1 : 0);
            themeIconView.playAnimation();

            int[] pos = new int[2];
            themeIconView.getLocationInWindow(pos);
            pos[0] += themeIconView.getMeasuredWidth() / 2;
            pos[1] += themeIconView.getMeasuredHeight() / 2;
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needSetDayNightTheme, themeInfo, false, pos, -1, toDark, themeIconView);
            themeIconView.setContentDescription(LocaleController.getString(toDark ? R.string.AccDescrSwitchToDayTheme : R.string.AccDescrSwitchToNightTheme));
        });

        frameLayout2 = new FrameLayout(context);
        frameContainerView.addView(frameLayout2, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP, 0, 78, 0, 0));

        TextureView textureView = new TextureView(context);
        frameLayout2.addView(textureView, LayoutHelper.createFrame(ICON_WIDTH_DP, ICON_HEIGHT_DP, Gravity.CENTER));
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surface, int width, int height) {
                if (eglThread == null && surface != null) {
                    eglThread = new EGLThread(surface);
                    eglThread.setSurfaceTextureSize(width, height);
                    eglThread.postRunnable(()->{
                        float time = (System.currentTimeMillis() - currentDate) / 1000.0f;
                        Intro.setPage(currentViewPagerPage);
                        Intro.setDate(time);
                        Intro.onDrawFrame(0);
                        if (eglThread != null && eglThread.isAlive() && eglThread.eglDisplay != null && eglThread.eglSurface != null) {
                            try {
                                eglThread.egl10.eglSwapBuffers(eglThread.eglDisplay, eglThread.eglSurface);
                            } catch (Exception ignored) {} // If display or surface already destroyed
                        }
                    });
                    eglThread.postRunnable(eglThread.drawRunnable);
                }
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surface, final int width, final int height) {
                if (eglThread != null) {
                    eglThread.setSurfaceTextureSize(width, height);
                }
            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {
                if (eglThread != null) {
                    eglThread.shutdown();
                    eglThread = null;
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) {

            }
        });

        cookieLogoView = new CookieLogoView(context);
        frameLayout2.addView(cookieLogoView, LayoutHelper.createFrame(ICON_HEIGHT_DP, ICON_HEIGHT_DP, Gravity.CENTER));
        cookieLogoView.startSpin();

        viewPager = new ViewPager(context);
        viewPager.setAdapter(new IntroAdapter());
        viewPager.setPageMargin(0);
        viewPager.setOffscreenPageLimit(1);
        frameContainerView.addView(viewPager, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        viewPager.addOnPageChangeListener(new ViewPager.OnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                bottomPages.setPageOffset(position, positionOffset);

                if (cookieLogoView != null) {
                    float f = Math.max(0f, Math.min(1f, position + positionOffset));
                    cookieLogoView.setAlpha(1f - f);
                    cookieLogoView.setScaleX(1f - 0.25f * f);
                    cookieLogoView.setScaleY(1f - 0.25f * f);
                }

                float width = viewPager.getMeasuredWidth();
                if (width == 0) {
                    return;
                }
                float offset = (position * width + positionOffsetPixels - currentViewPagerPage * width) / width;
                Intro.setScrollOffset(offset);
            }

            @Override
            public void onPageSelected(int i) {
                currentViewPagerPage = i;
            }

            @Override
            public void onPageScrollStateChanged(int i) {
                if (i == ViewPager.SCROLL_STATE_DRAGGING) {
                    dragging = true;
                    startDragX = viewPager.getCurrentItem() * viewPager.getMeasuredWidth();
                } else if (i == ViewPager.SCROLL_STATE_IDLE || i == ViewPager.SCROLL_STATE_SETTLING) {
                    if (dragging) {
                        justEndDragging = true;
                        dragging = false;
                    }
                    if (lastPage != viewPager.getCurrentItem()) {
                        lastPage = viewPager.getCurrentItem();
                    }
                }
            }
        });

        startMessagingButtonBackground = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, null);
        startMessagingButton = new TextView(context) {
            private final CellFlickerDrawable cellFlickerDrawable = new CellFlickerDrawable(); {
                cellFlickerDrawable.drawFrame = false;
                cellFlickerDrawable.repeatProgress = 2f;
            }

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                startMessagingButtonBackground.setBounds(0, 0, w, h);
                startMessagingButtonBackground.setCornerRadius(Math.min(w, h) / 2f);
                cellFlickerDrawable.setParentWidth(w);
            }

            @Override
            public void draw(@NonNull Canvas canvas) {
                startMessagingButtonBackground.draw(canvas);
                super.draw(canvas);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                AndroidUtilities.rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
                cellFlickerDrawable.draw(canvas, AndroidUtilities.rectTmp, getMeasuredHeight() / 2f, null);
                invalidate();
            }

            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int size = MeasureSpec.getSize(widthMeasureSpec);
                if (size > dp(260)) {
                    super.onMeasure(MeasureSpec.makeMeasureSpec(dp(320), MeasureSpec.EXACTLY), heightMeasureSpec);
                } else {
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }
            }
        };
        ScaleStateListAnimator.apply(startMessagingButton, .02f, 1.2f);
        startMessagingButton.setText(LocaleController.getString(R.string.StartMessaging));
        startMessagingButton.setGravity(Gravity.CENTER);
        startMessagingButton.setTypeface(AndroidUtilities.bold());
        startMessagingButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        startMessagingButton.setPadding(dp(34), 0, dp(34), 0);
        frameContainerView.addView(startMessagingButton, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM, 16, 0, 16, 76));
        startMessagingButton.setOnClickListener(view -> {
            if (startPressed) {
                return;
            }
            startPressed = true;

            presentFragment(new LoginActivity().setIntroView(frameContainerView, startMessagingButton), true);
            destroyed = true;
        });

        bottomPages = new BottomPagesView(context, viewPager, 6);
        frameContainerView.addView(bottomPages, LayoutHelper.createFrame(66, 5, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, ICON_HEIGHT_DP + 200, 0, 0));

        switchLanguageTextView = new TextView(context);
        switchLanguageTextView.setGravity(Gravity.CENTER);
        switchLanguageTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        frameContainerView.addView(switchLanguageTextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 30, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 20));
        switchLanguageTextView.setOnClickListener(v -> {
            if (startPressed || localeInfo == null) {
                return;
            }
            startPressed = true;

            AlertDialog loaderDialog = new AlertDialog(v.getContext(), AlertDialog.ALERT_TYPE_SPINNER);
            loaderDialog.setCanCancel(false);
            loaderDialog.showDelayed(1000);

            NotificationCenter.getGlobalInstance().addObserver(new NotificationCenter.NotificationCenterDelegate() {
                @Override
                public void didReceivedNotification(int id, int account, Object... args) {
                    if (id == NotificationCenter.reloadInterface) {
                        loaderDialog.dismiss();

                        NotificationCenter.getGlobalInstance().removeObserver(this, id);
                        AndroidUtilities.runOnUIThread(()->{
                            presentFragment(new LoginActivity().setIntroView(frameContainerView, startMessagingButton), true);
                            destroyed = true;
                        }, 100);
                    }
                }
            }, NotificationCenter.reloadInterface);
            LocaleController.getInstance().applyLanguage(localeInfo, true, false, currentAccount);
        });

        frameContainerView.addView(themeFrameLayout, LayoutHelper.createFrame(64, 64, Gravity.TOP | Gravity.RIGHT, 0, themeMargin, themeMargin, 0));

        fragmentView = scrollView;

        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.suggestedLangpack);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.configLoaded);
        ConnectionsManager.getInstance(currentAccount).updateDcSettings();
        LocaleController.getInstance().loadRemoteLanguages(currentAccount);
        checkContinueText();
        justCreated = true;

        updateColors(false);

        return fragmentView;
    }

    @SuppressLint("SourceLockedOrientationActivity")
    @Override
    public void onResume() {
        super.onResume();
        if (justCreated) {
            if (LocaleController.isRTL) {
                viewPager.setCurrentItem(6);
                lastPage = 6;
            } else {
                viewPager.setCurrentItem(0);
                lastPage = 0;
            }
            justCreated = false;
        }
        AndroidUtilities.lockOrientation(getParentActivity(), ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    @Override
    public void onPause() {
        super.onPause();
        AndroidUtilities.unlockOrientation(getParentActivity());
    }

    @Override
    public boolean hasForceLightStatusBar() {
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        destroyed = true;
        AndroidUtilities.cancelRunOnUIThread(reloadGlTexturesRunnable);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.suggestedLangpack);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.configLoaded);
        MessagesController.getGlobalMainSettings().edit().putLong("intro_crashed_time", 0).apply();
    }

    private void checkContinueText() {
        LocaleController.LocaleInfo englishInfo = null;
        LocaleController.LocaleInfo systemInfo = null;
        LocaleController.LocaleInfo currentLocaleInfo = LocaleController.getInstance().getCurrentLocaleInfo();
        String systemLang = MessagesController.getInstance(currentAccount).suggestedLangCode;
        if (systemLang == null || systemLang.equals("en") && LocaleController.getInstance().getSystemDefaultLocale().getLanguage() != null && !LocaleController.getInstance().getSystemDefaultLocale().getLanguage().equals("en")) {
            systemLang = LocaleController.getInstance().getSystemDefaultLocale().getLanguage();
            if (systemLang == null) {
                systemLang = "en";
            }
        }

        String arg = systemLang.contains("-") ? systemLang.split("-")[0] : systemLang;
        String alias = LocaleController.getLocaleAlias(arg);
        for (int a = 0; a < LocaleController.getInstance().languages.size(); a++) {
            LocaleController.LocaleInfo info = LocaleController.getInstance().languages.get(a);
            if (info.shortName.equals("en")) {
                englishInfo = info;
            }
            if (info.shortName.replace("_", "-").equals(systemLang) || info.shortName.equals(arg) || info.shortName.equals(alias)) {
                systemInfo = info;
            }
            if (englishInfo != null && systemInfo != null) {
                break;
            }
        }
        if (englishInfo == null || systemInfo == null || englishInfo == systemInfo) {
            return;
        }
        TLRPC.TL_langpack_getStrings req = new TLRPC.TL_langpack_getStrings();
        if (systemInfo != currentLocaleInfo) {
            req.lang_code = systemInfo.getLangCode();
            localeInfo = systemInfo;
        } else {
            req.lang_code = englishInfo.getLangCode();
            localeInfo = englishInfo;
        }
        req.keys.add("ContinueOnThisLanguage");
        String finalSystemLang = systemLang;
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            if (response instanceof Vector) {
                Vector vector = (Vector) response;
                if (vector.objects.isEmpty()) {
                    return;
                }
                final TLRPC.LangPackString string = (TLRPC.LangPackString) vector.objects.get(0);
                if (string instanceof TLRPC.TL_langPackString) {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!destroyed) {
                            switchLanguageTextView.setText(string.value);
                            SharedPreferences preferences = MessagesController.getGlobalMainSettings();
                            preferences.edit().putString("language_showed2", finalSystemLang.toLowerCase()).apply();
                        }
                    });
                }
            }
        }, ConnectionsManager.RequestFlagWithoutLogin);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.suggestedLangpack || id == NotificationCenter.configLoaded) {
            checkContinueText();
        }
    }

    public IntroActivity setOnLogout() {
        isOnLogout = true;
        return this;
    }

    @Override
    public AnimatorSet onCustomTransitionAnimation(boolean isOpen, Runnable callback) {
        if (isOnLogout) {
            AnimatorSet set = new AnimatorSet().setDuration(50);
            set.playTogether(ValueAnimator.ofFloat());
            return set;
        }
        return null;
    }

    private class IntroAdapter extends PagerAdapter {
        @Override
        public int getCount() {
            return titles.length;
        }

        @NonNull
        @Override
        public Object instantiateItem(ViewGroup container, int position) {
            TextView headerTextView = new TextView(container.getContext());
            headerTextView.setTag(pagerHeaderTag);
            TextView messageTextView = new TextView(container.getContext());
            messageTextView.setTag(pagerMessageTag);

            FrameLayout frameLayout = new FrameLayout(container.getContext()) {
                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                    int oneFourth = (bottom - top) / 4;
                    int y = (oneFourth * 3 - dp(275)) / 2;
                    y += dp(ICON_HEIGHT_DP);
                    y += dp(16 + 9);
                    int x = dp(18);
                    headerTextView.layout(x, y, x + headerTextView.getMeasuredWidth(), y + headerTextView.getMeasuredHeight());

                    y += (int) headerTextView.getTextSize();
                    y += dp(18);
                    x = dp(16);
                    messageTextView.layout(x, y, x + messageTextView.getMeasuredWidth(), y + messageTextView.getMeasuredHeight());
                }
            };

            ThemeBind.textColor(headerTextView, Theme.key_windowBackgroundWhiteBlackText);
            headerTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26);
            headerTextView.setTypeface(AndroidUtilities.bold());
            headerTextView.setGravity(Gravity.CENTER);
            frameLayout.addView(headerTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 18, 244, 18, 0));

            ThemeBind.textColor(messageTextView, Theme.key_windowBackgroundWhiteBlackText);
            messageTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            messageTextView.setLineSpacing(dpf2(2.33f), 1f);
            messageTextView.setGravity(Gravity.CENTER);
            frameLayout.addView(messageTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 16, 286, 16, 0));

            container.addView(frameLayout, 0);

            headerTextView.setText(titles[position]);
            messageTextView.setText(AndroidUtilities.replaceTags(messages[position]));

            return frameLayout;
        }

        @Override
        public void destroyItem(ViewGroup container, int position, @NonNull Object object) {
            container.removeView((View) object);
        }

        @Override
        public void setPrimaryItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
            super.setPrimaryItem(container, position, object);
            bottomPages.setCurrentPage(position);
            currentViewPagerPage = position;
        }

        @Override
        public boolean isViewFromObject(View view, @NonNull Object object) {
            return view.equals(object);
        }

        @Override
        public void restoreState(Parcelable arg0, ClassLoader arg1) {
        }

        @Override
        public Parcelable saveState() {
            return null;
        }

        @Override
        public void unregisterDataSetObserver(@NonNull DataSetObserver observer) {
            if (observer != null) {
                super.unregisterDataSetObserver(observer);
            }
        }
    }

    public class EGLThread extends DispatchQueue {

        private final static int EGL_CONTEXT_CLIENT_VERSION = 0x3098;
        private final static int EGL_OPENGL_ES2_BIT = 4;
        private SurfaceTexture surfaceTexture;
        private EGL10 egl10;
        private EGLDisplay eglDisplay;
        private EGLConfig eglConfig;
        private EGLContext eglContext;
        private EGLSurface eglSurface;
        private boolean initied;
        private final int[] textures = new int[24];

        private float maxRefreshRate;
        private long lastDrawFrame;

        // the old mask painted a theme-colored frame with a round hole around the logo (the dark ring); not needed anymore
        private final GenericProvider<Void, Bitmap> telegramMaskProvider = v -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);

        public EGLThread(SurfaceTexture surface) {
            super("EGLThread");
            surfaceTexture = surface;
        }

        private boolean initGL() {
            egl10 = (EGL10) EGLContext.getEGL();

            eglDisplay = egl10.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY);
            if (eglDisplay == EGL10.EGL_NO_DISPLAY) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("eglGetDisplay failed " + GLUtils.getEGLErrorString(egl10.eglGetError()));
                }
                finish();
                return false;
            }

            int[] version = new int[2];
            if (!egl10.eglInitialize(eglDisplay, version)) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("eglInitialize failed " + GLUtils.getEGLErrorString(egl10.eglGetError()));
                }
                finish();
                return false;
            }

            int[] configsCount = new int[1];
            EGLConfig[] configs = new EGLConfig[1];
            int[] configSpec;
            if (EmuDetector.with(getParentActivity()).detect()) {
                configSpec = new int[] {
                        EGL10.EGL_RED_SIZE, 8,
                        EGL10.EGL_GREEN_SIZE, 8,
                        EGL10.EGL_BLUE_SIZE, 8,
                        EGL10.EGL_ALPHA_SIZE, 8,
                        EGL10.EGL_DEPTH_SIZE, 24,
                        EGL10.EGL_NONE
                };
            } else {
                configSpec = new int[] {
                        EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                        EGL10.EGL_RED_SIZE, 8,
                        EGL10.EGL_GREEN_SIZE, 8,
                        EGL10.EGL_BLUE_SIZE, 8,
                        EGL10.EGL_ALPHA_SIZE, 8,
                        EGL10.EGL_DEPTH_SIZE, 24,
                        EGL10.EGL_STENCIL_SIZE, 0,
                        EGL10.EGL_SAMPLE_BUFFERS, 1,
                        EGL10.EGL_SAMPLES, 2,
                        EGL10.EGL_NONE
                };
            }
            if (!egl10.eglChooseConfig(eglDisplay, configSpec, configs, 1, configsCount)) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("eglChooseConfig failed " + GLUtils.getEGLErrorString(egl10.eglGetError()));
                }
                finish();
                return false;
            } else if (configsCount[0] > 0) {
                eglConfig = configs[0];
            } else {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("eglConfig not initialized");
                }
                finish();
                return false;
            }

            int[] attrib_list = { EGL_CONTEXT_CLIENT_VERSION, 2, EGL10.EGL_NONE };
            eglContext = egl10.eglCreateContext(eglDisplay, eglConfig, EGL10.EGL_NO_CONTEXT, attrib_list);
            if (eglContext == null) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("eglCreateContext failed " + GLUtils.getEGLErrorString(egl10.eglGetError()));
                }
                finish();
                return false;
            }

            if (surfaceTexture instanceof SurfaceTexture) {
                eglSurface = egl10.eglCreateWindowSurface(eglDisplay, eglConfig, surfaceTexture, null);
            } else {
                finish();
                return false;
            }

            if (eglSurface == null || eglSurface == EGL10.EGL_NO_SURFACE) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("createWindowSurface failed " + GLUtils.getEGLErrorString(egl10.eglGetError()));
                }
                finish();
                return false;
            }
            if (!egl10.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.e("eglMakeCurrent failed " + GLUtils.getEGLErrorString(egl10.eglGetError()));
                }
                finish();
                return false;
            }

            GLES20.glGenTextures(23, textures, 0);
            loadTexture(R.drawable.intro_fast_arrow_shadow, 0);
            loadTexture(R.drawable.intro_fast_arrow, 1);
            loadTexture(R.drawable.intro_fast_body, 2);
            loadTexture(R.drawable.intro_fast_spiral, 3);
            loadTexture(R.drawable.intro_ic_bubble_dot, 4);
            loadTexture(R.drawable.intro_ic_bubble, 5);
            loadTexture(R.drawable.intro_ic_cam_lens, 6);
            loadTexture(R.drawable.intro_ic_cam, 7);
            loadTexture(R.drawable.intro_ic_pencil, 8);
            loadTexture(R.drawable.intro_ic_pin, 9);
            loadTexture(R.drawable.intro_ic_smile_eye, 10);
            loadTexture(R.drawable.intro_ic_smile, 11);
            loadTexture(R.drawable.intro_ic_videocam, 12);
            loadTexture(R.drawable.intro_knot_down, 13);
            loadTexture(R.drawable.intro_knot_up, 14);
            loadTexture(R.drawable.intro_powerful_infinity_white, 15);
            loadTexture(R.drawable.intro_powerful_infinity, 16);
            loadTexture(R.drawable.intro_powerful_mask, 17, Theme.getColor(Theme.key_windowBackgroundWhite), false);
            loadTexture(R.drawable.intro_powerful_star, 18);
            loadTexture(R.drawable.intro_private_door, 19);
            loadTexture(R.drawable.intro_private_screw, 20);
            loadTexture(v -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), 21);
            loadTexture(v -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), 22);
            loadTexture(telegramMaskProvider, 23);

            updateTelegramTextures();
            updatePowerfulTextures();
            Intro.setPrivateTextures(textures[19], textures[20]);
            Intro.setFreeTextures(textures[14], textures[13]);
            Intro.setFastTextures(textures[2], textures[3], textures[1], textures[0]);
            Intro.setIcTextures(textures[4], textures[5], textures[6], textures[7], textures[8], textures[9], textures[10], textures[11], textures[12]);
            Intro.onSurfaceCreated();
            currentDate = System.currentTimeMillis() - 1000;

            return true;
        }

        public void updateTelegramTextures() {
            Intro.setTelegramTextures(textures[22], textures[21], textures[23]);
        }

        public void updatePowerfulTextures() {
            Intro.setPowerfulTextures(textures[17], textures[18], textures[16], textures[15]);
        }

        public void finish() {
            if (eglSurface != null) {
                egl10.eglMakeCurrent(eglDisplay, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
                egl10.eglDestroySurface(eglDisplay, eglSurface);
                eglSurface = null;
            }
            if (eglContext != null) {
                egl10.eglDestroyContext(eglDisplay, eglContext);
                eglContext = null;
            }
            if (eglDisplay != null) {
                egl10.eglTerminate(eglDisplay);
                eglDisplay = null;
            }
        }

        private Runnable drawRunnable = new Runnable() {
            @Override
            public void run() {
                if (!initied) {
                    return;
                }

                long current = System.currentTimeMillis();
                if (!eglContext.equals(egl10.eglGetCurrentContext()) || !eglSurface.equals(egl10.eglGetCurrentSurface(EGL10.EGL_DRAW))) {
                    if (!egl10.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                        if (BuildVars.LOGS_ENABLED) {
                            FileLog.e("eglMakeCurrent failed " + GLUtils.getEGLErrorString(egl10.eglGetError()));
                        }
                        return;
                    }
                }
                int deltaDrawMs = (int) Math.min(current - lastDrawFrame, 16);
                float time = (current - currentDate) / 1000.0f;
                Intro.setPage(currentViewPagerPage);
                Intro.setDate(time);
                Intro.onDrawFrame(deltaDrawMs);
                egl10.eglSwapBuffers(eglDisplay, eglSurface);
                lastDrawFrame = current;

                if (maxRefreshRate == 0) {
                    WindowManager wm = (WindowManager) ApplicationLoader.applicationContext.getSystemService(Context.WINDOW_SERVICE);
                    Display display = wm.getDefaultDisplay();
                    float[] rates = display.getSupportedRefreshRates();
                    float maxRate = 0;
                    for (float rate : rates) {
                        if (rate > maxRate) {
                            maxRate = rate;
                        }
                    }
                    maxRefreshRate = maxRate;
                }

                long drawMs = System.currentTimeMillis() - current;
                postRunnable(drawRunnable, Math.max((long) (1000 / maxRefreshRate) - drawMs, 0));
            }
        };

        private void loadTexture(GenericProvider<Void, Bitmap> bitmapProvider, int index) {
            loadTexture(bitmapProvider, index, false);
        }

        private void loadTexture(GenericProvider<Void, Bitmap> bitmapProvider, int index, boolean rebind) {
            if (rebind) {
                GLES20.glDeleteTextures(1, textures, index);
                GLES20.glGenTextures(1, textures, index);
            }
            Bitmap bm = bitmapProvider.provide(null);
            GLES20.glBindTexture(GL10.GL_TEXTURE_2D, textures[index]);
            GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_MIN_FILTER, GL10.GL_LINEAR);
            GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_MAG_FILTER, GL10.GL_LINEAR);
            GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_WRAP_S, GL10.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_WRAP_T, GL10.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GL10.GL_TEXTURE_2D, 0, bm, 0);
            bm.recycle();
        }

        private void loadTexture(int resId, int index) {
            loadTexture(resId, index, 0, false);
        }

        private void loadTexture(int resId, int index, int tintColor, boolean rebind) {
            Drawable drawable = getParentActivity().getResources().getDrawable(resId);
            if (drawable instanceof BitmapDrawable) {
                if (rebind) {
                    GLES20.glDeleteTextures(1, textures, index);
                    GLES20.glGenTextures(1, textures, index);
                }

                Bitmap bitmap = ((BitmapDrawable) drawable).getBitmap();
                GLES20.glBindTexture(GL10.GL_TEXTURE_2D, textures[index]);
                GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_MIN_FILTER, GL10.GL_LINEAR);
                GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_MAG_FILTER, GL10.GL_LINEAR);
                GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_WRAP_S, GL10.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_WRAP_T, GL10.GL_CLAMP_TO_EDGE);

                if (tintColor != 0) {
                    Bitmap tempBitmap = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(tempBitmap);
                    Paint tempPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
                    tempPaint.setColorFilter(new PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN));
                    canvas.drawBitmap(bitmap, 0, 0, tempPaint);
                    GLUtils.texImage2D(GL10.GL_TEXTURE_2D, 0, tempBitmap, 0);
                    tempBitmap.recycle();
                } else {
                    GLUtils.texImage2D(GL10.GL_TEXTURE_2D, 0, bitmap, 0);
                }
            }
        }

        public void shutdown() {
            postRunnable(() -> {
                finish();
                Looper looper = Looper.myLooper();
                if (looper != null) {
                    looper.quit();
                }
            });
        }

        public void setSurfaceTextureSize(int width, int height) {
            Intro.onSurfaceChanged(width, height, Math.min(width / 150.0f, height / 150.0f), 0);
        }

        @Override
        public void run() {
            initied = initGL();
            super.run();
        }
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        return SimpleThemeDescription.createThemeDescriptions(() -> updateColors(true), Theme.key_windowBackgroundWhite,
                Theme.key_windowBackgroundWhiteBlueText4, Theme.key_chats_actionBackground, Theme.key_chats_actionPressedBackground,
                Theme.key_featuredStickers_buttonText, Theme.key_windowBackgroundWhiteBlackText);
    }

    private void updateColors(boolean fromTheme) {
        startMessagingButtonBackground.setColors(new int[]{getThemedColor(Theme.key_featuredStickers_addButton), getThemedColor(Theme.key_featuredStickers_addButton2)});
        fragmentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        switchLanguageTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        startMessagingButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        startMessagingButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(24), Color.TRANSPARENT, Theme.getColor(Theme.key_featuredStickers_addButtonPressed)));
        darkThemeDrawable.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_featuredStickers_addButton), PorterDuff.Mode.SRC_IN));
        bottomPages.invalidate();
        glTexturesColor = Theme.getColor(Theme.key_windowBackgroundWhite);
        if (fromTheme) {
            if (eglThread != null) {
                eglThread.postRunnable(()->{
                    eglThread.loadTexture(R.drawable.intro_powerful_mask, 17, Theme.getColor(Theme.key_windowBackgroundWhite), true);
                    eglThread.updatePowerfulTextures();

                    eglThread.loadTexture(eglThread.telegramMaskProvider, 23, true);
                    eglThread.updateTelegramTextures();

                    Intro.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                });
            }
            for (int i = 0; i < viewPager.getChildCount(); i++) {
                View ch = viewPager.getChildAt(i);
                TextView headerTextView = ch.findViewWithTag(pagerHeaderTag);
                headerTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                TextView messageTextView = ch.findViewWithTag(pagerMessageTag);
                messageTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            }
        } else Intro.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
    }

    private int glTexturesColor;
    private final Runnable reloadGlTexturesRunnable = new Runnable() {
        @Override
        public void run() {
            reloadGlTextures();
        }
    };

    // last colors applied by onThemeColorsChanged(): avoids per-frame allocations
    private int lastButtonColor1, lastButtonColor2, lastDarkThemeColor;

    @Override
    public void onThemeColorsChanged() {
        try {
            if (fragmentView == null) {
                return;
            }
            final int buttonColor1 = getThemedColor(Theme.key_featuredStickers_addButton);
            final int buttonColor2 = getThemedColor(Theme.key_featuredStickers_addButton2);
            if (startMessagingButtonBackground != null && (buttonColor1 != lastButtonColor1 || buttonColor2 != lastButtonColor2)) {
                lastButtonColor1 = buttonColor1;
                lastButtonColor2 = buttonColor2;
                startMessagingButtonBackground.setColors(new int[]{buttonColor1, buttonColor2});
            }
            fragmentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            if (switchLanguageTextView != null) {
                switchLanguageTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
            }
            if (startMessagingButton != null) {
                startMessagingButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
                Theme.setSelectorDrawableColor(startMessagingButton.getBackground(), Theme.getColor(Theme.key_featuredStickers_addButtonPressed), true);
            }
            final int darkThemeColor = Theme.getColor(Theme.key_featuredStickers_addButton);
            if (darkThemeDrawable != null && darkThemeColor != lastDarkThemeColor) {
                lastDarkThemeColor = darkThemeColor;
                darkThemeDrawable.setColorFilter(new PorterDuffColorFilter(darkThemeColor, PorterDuff.Mode.SRC_IN));
            }
            if (bottomPages != null) {
                bottomPages.invalidate();
            }
            if (viewPager != null) {
                for (int i = 0; i < viewPager.getChildCount(); i++) {
                    View ch = viewPager.getChildAt(i);
                    TextView headerTextView = ch.findViewWithTag(pagerHeaderTag);
                    if (headerTextView != null) {
                        headerTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                    }
                    TextView messageTextView = ch.findViewWithTag(pagerMessageTag);
                    if (messageTextView != null) {
                        messageTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                    }
                }
            }
            if (eglThread != null && glTexturesColor != Theme.getColor(Theme.key_windowBackgroundWhite)) {
                // textures are heavy: reload once the theme animation settled
                AndroidUtilities.cancelRunOnUIThread(reloadGlTexturesRunnable);
                AndroidUtilities.runOnUIThread(reloadGlTexturesRunnable, 100);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void reloadGlTextures() {
        try {
            final int color = Theme.getColor(Theme.key_windowBackgroundWhite);
            final EGLThread eglThread = this.eglThread;
            if (eglThread == null || fragmentView == null || glTexturesColor == color) {
                return;
            }
            glTexturesColor = color;
            eglThread.postRunnable(() -> {
                eglThread.loadTexture(R.drawable.intro_powerful_mask, 17, color, true);
                eglThread.updatePowerfulTextures();

                eglThread.loadTexture(eglThread.telegramMaskProvider, 23, true);
                eglThread.updateTelegramTextures();

                Intro.setBackgroundColor(color);
            });
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    @Override
    public boolean isLightStatusBar() {
        int color = Theme.getColor(Theme.key_windowBackgroundWhite, null, true);
        return ColorUtils.calculateLuminance(color) > 0.7f;
    }
}
