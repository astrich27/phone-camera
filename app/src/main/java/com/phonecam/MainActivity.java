package com.phonecam;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.RggbChannelVector;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * PhoneCam: телефон превращается в веб-камеру для ноутбука на Arch.
 * Камера -> H.264 (MediaCodec) -> TCP, на ноутбуке ffmpeg пишет в v4l2loopback.
 */
public class MainActivity extends Activity implements SurfaceHolder.Callback {

    private static final int REQ_PERM = 10;
    private static final String EXTRA_AUTOSTART = "autostart";

    private static final int[] FPS_OPTIONS = {24, 30, 60};
    private static final int[] MBPS_OPTIONS = {4, 8, 12, 20};
    private static final int[] PORT_OPTIONS = {5000, 5050, 5555};

    // настройки
    private Prefs prefs;
    private int width = 1920;
    private int height = 1080;
    private int fps = 30;
    private int mbps = 8;
    private int port = 5000;
    private boolean useFront = false;

    // камера
    private CameraManager cameraManager;
    private CameraCharacteristics chars;
    private String backId;
    private String frontId;
    private String cameraId;
    private CameraDevice cameraDevice;
    private volatile boolean opening = false;
    private CameraCaptureSession session;
    private CaptureRequest.Builder requestBuilder;
    private HandlerThread camThread;
    private Handler camHandler;

    private Surface previewSurface;
    private Surface encoderSurface;
    private MediaCodec encoder;
    private Thread drainThread;
    private volatile boolean encoderRunning = false;
    private volatile boolean streaming = false;
    private byte[] csd0;
    private byte[] csd1;
    private volatile boolean sentParams = false;
    private long framesPushed = 0;
    private long bytesPushed = 0;
    private long statsSince = 0;

    // сеть
    private TcpServer tcp;
    private String clientAddress = null;
    private boolean autoStart = true;
    private boolean autoStartDone = false;

    // ручные настройки
    private volatile boolean manualFocus = false;
    private volatile boolean manualWb = false;
    private volatile boolean manualExp = false;
    private volatile float zoom = 1f;
    private volatile float focusDiopter = 0f;
    private volatile int kelvin = 5000;
    private volatile int isoValue = 400;
    private volatile long shutterNs = 33_333_333L;
    private volatile int evSteps = 0;

    private float maxFocusDiopter = 0f;
    private float maxZoom = 1f;
    private Rect activeArray;
    private Range<Integer> evRange;
    private Range<Integer> isoRange;
    private Range<Long> shutterRange;
    private Range<Integer> fpsRange;
    private Size[] supportedSizes = new Size[0];

    // подсветка и качество обработки
    private boolean hasFlash = false;
    private volatile boolean torchOn = false;
    private volatile boolean hqProcessing = false;
    private int[] tonemapModes;
    private int[] edgeModes;
    private int[] nrModes;
    private int[] aberrationModes;
    private int[] hotPixelModes;
    private int[] shadingModes;

    // UI
    private Ui.Pill statusPill;
    private Ui.Pill overlayRes;
    private Ui.Pill overlayFps;
    private Ui.Pill overlayRate;
    private Ui.Pill overlayClient;
    private Ui.Action action;
    private TextView connectionTitle;
    private TextView connectionHint;
    private TextView commandText;
    private PreviewBox previewBox;
    private SurfaceView previewView;
    private LinearLayout resRow;
    private LinearLayout fpsRow;
    private LinearLayout mbpsRow;
    private LinearLayout portRow;
    private LinearLayout camRow;
    private Ui.Chip[] resChips = new Ui.Chip[0];
    private Ui.Chip[] fpsChips = new Ui.Chip[0];
    private Ui.Chip[] mbpsChips = new Ui.Chip[0];
    private Ui.Chip[] portChips = new Ui.Chip[0];
    private Ui.Chip backChip;
    private Ui.Chip frontChip;
    private Ui.Chip torchChip;
    private Ui.Chip procAutoChip;
    private Ui.Chip procFastChip;
    private Ui.Slider zoomSlider;
    private Ui.Slider focusSlider;
    private Ui.Slider wbSlider;
    private Ui.Slider evSlider;
    private Ui.Slider isoSlider;
    private Ui.Slider shutterSlider;
    private Ui.Chip expAutoChip;
    private Ui.Chip expManualChip;
    private TextView footerState;

    private ScaleGestureDetector detector;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        autoStart = getIntent() == null
                || getIntent().getBooleanExtra(EXTRA_AUTOSTART, true);

        prefs = new Prefs(this);
        if (prefs.version() < 2) {
            prefs.setSize(1920, 1080);
            prefs.setFps(30);
            prefs.setMbps(8);
            prefs.setVersion(2);
        }
        width = prefs.width();
        height = prefs.height();
        fps = prefs.fps();
        mbps = prefs.mbps();
        port = prefs.port();
        useFront = prefs.front();

        camThread = new HandlerThread("phonecam-camera");
        camThread.start();
        camHandler = new Handler(camThread.getLooper());
        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);

        detector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (maxZoom <= 1f) return false;
                setZoom(zoom * d.getScaleFactor(), true);
                return true;
            }
        });

        buildUi();
        updateStats();
        setStatus("Готов", Ui.ACCENT);

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_PERM);
        } else {
            startCamera();
        }
    }

    // ---------------------------------------------------------------- UI

    private void buildUi() {
        FrameLayout window = new FrameLayout(this);
        window.setBackgroundColor(Ui.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(Ui.gradient(Ui.BG, Ui.BG_GRADIENT_END, this, 0, 0));

        LinearLayout content = Ui.column(this);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 32));

        content.addView(buildHeader());
        content.addView(buildPreviewCard());
        content.addView(buildAction());
        content.addView(buildQualityCard());
        content.addView(buildConnectionCard());
        content.addView(buildCameraCard());
        content.addView(buildManualCard());
        content.addView(buildHelpCard());

        scroll.addView(content);
        window.addView(scroll);
        setContentView(window);
    }

    private View buildHeader() {
        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 16));

        LinearLayout logo = Ui.row(this);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(Ui.round(Ui.ACCENT_SOFT, this, 14, 0xFF1E5346));
        IconView glyph = new IconView(this, IconView.CAMERA);
        glyph.setColor(Ui.ACCENT);
        logo.addView(glyph, Ui.lp(Ui.dp(this, 22), Ui.dp(this, 22)));
        head.addView(logo, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));

        LinearLayout titles = Ui.column(this);
        TextView title = Ui.text(this, "PhoneCam", 20f, Ui.TEXT, Ui.FONT_MEDIUM);
        TextView sub = Ui.text(this, "телефон → веб-камера на ноутбуке", 12f, Ui.TEXT_FAINT);
        titles.addView(title);
        LinearLayout.LayoutParams sp = Ui.matchWrap();
        sp.topMargin = Ui.dp(this, 4);
        sub.setLayoutParams(sp);
        titles.addView(sub);
        LinearLayout.LayoutParams tp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Ui.dp(this, 12);
        tp.rightMargin = Ui.dp(this, 8);
        head.addView(titles, tp);

        statusPill = Ui.pill(this);
        head.addView(statusPill.view);
        return head;
    }

    private View buildPreviewCard() {
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.gradient(0xFF10161F, 0xFF0A0E14, this, 22, Ui.STROKE));
        card.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));

        previewBox = new PreviewBox(this);
        previewBox.setBackground(Ui.round(0xFF05080C, this, 16, 0));
        previewBox.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                return detector.onTouchEvent(e);
            }
        });

        previewView = new SurfaceView(this);
        previewView.getHolder().addCallback(this);
        previewBox.addView(previewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout overlay = Ui.column(this);
        overlay.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));

        LinearLayout topLine = Ui.row(this);
        overlayRes = Ui.pill(this);
        overlayFps = Ui.pill(this);
        overlayRate = Ui.pill(this);
        styleOverlayPill(overlayRes);
        styleOverlayPill(overlayFps);
        styleOverlayPill(overlayRate);
        topLine.addView(overlayRes.view);
        LinearLayout.LayoutParams g1 = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        g1.leftMargin = Ui.dp(this, 6);
        overlayFps.view.setLayoutParams(g1);
        topLine.addView(overlayFps.view);
        g1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        g1.leftMargin = Ui.dp(this, 6);
        overlayRate.view.setLayoutParams(g1);
        topLine.addView(overlayRate.view);
        overlay.addView(topLine);

        overlayClient = Ui.pill(this);
        styleOverlayPill(overlayClient);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = Ui.dp(this, 6);
        overlayClient.view.setLayoutParams(cp);
        overlay.addView(overlayClient.view);
        overlay.setGravity(Gravity.BOTTOM);

        previewBox.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(previewBox);
        return wrap(card);
    }

    private void styleOverlayPill(Ui.Pill p) {
        p.view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
        p.view.setPadding(Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
    }

    private View buildAction() {
        LinearLayout holder = Ui.column(this);

        action = Ui.action(this);
        action.set("Начать трансляцию", false);
        action.view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (streaming) {
                    stopStreaming();
                } else {
                    startStreaming();
                }
            }
        });
        holder.addView(action.view);
        return wrap(holder);
    }

    private View buildQualityCard() {
        Ui.Card card = Ui.card(this, "Качество", "как телефон будет отдавать картинку", IconView.SLIDERS, true);
        card.addLabel("Разрешение");
        resRow = Ui.chipRow(this);
        card.add(Ui.hScroll(this, resRow));
        card.addLabel("Кадров в секунду");
        fpsRow = Ui.chipRow(this);
        card.add(Ui.hScroll(this, fpsRow));
        card.addLabel("Битрейт");
        mbpsRow = Ui.chipRow(this);
        card.add(Ui.hScroll(this, mbpsRow));
        card.addHint("Изменение на лету перезапускает захват на 1–2 секунды.");

        buildQualityChips();
        return wrap(card.root);
    }

    private void buildQualityChips() {
        resRow.removeAllViews();
        resChips = new Ui.Chip[0];
        List<Size> presets = presetSizes();
        for (int i = 0; i < presets.size(); i++) {
            final Size s = presets.get(i);
            Ui.Chip chip = Ui.chip(this, sizeLabel(s), new Runnable() {
                @Override
                public void run() {
                    applySize(s.getWidth(), s.getHeight());
                }
            });
            chip.select(s.getWidth() == width && s.getHeight() == height);
            Ui.addChip(resRow, chip, i == 0);
            resChips = append(resChips, chip);
        }

        fpsRow.removeAllViews();
        fpsChips = new Ui.Chip[0];
        for (int i = 0; i < FPS_OPTIONS.length; i++) {
            final int v = FPS_OPTIONS[i];
            Ui.Chip chip = Ui.chip(this, v + " к/с", new Runnable() {
                @Override
                public void run() {
                    applyFps(v);
                }
            });
            chip.select(v == fps);
            Ui.addChip(fpsRow, chip, i == 0);
            fpsChips = append(fpsChips, chip);
        }

        mbpsRow.removeAllViews();
        mbpsChips = new Ui.Chip[0];
        for (int i = 0; i < MBPS_OPTIONS.length; i++) {
            final int v = MBPS_OPTIONS[i];
            Ui.Chip chip = Ui.chip(this, v + " Мбит", new Runnable() {
                @Override
                public void run() {
                    applyMbps(v);
                }
            });
            chip.select(v == mbps);
            Ui.addChip(mbpsRow, chip, i == 0);
            mbpsChips = append(mbpsChips, chip);
        }
    }

    private View buildConnectionCard() {
        Ui.Card card = Ui.card(this, "Подключение", "USB-мост adb forward → ffmpeg", IconView.LINK, false);

        connectionTitle = Ui.text(this, "Сервер выключен", 14f, Ui.TEXT, Ui.FONT_MEDIUM);
        card.body.addView(connectionTitle);

        connectionHint = Ui.text(this, "Нажмите «Начать трансляцию», затем на ноутбуке:",
                12.5f, Ui.TEXT_DIM);
        LinearLayout.LayoutParams hp = Ui.matchWrap();
        hp.topMargin = Ui.dp(this, 6);
        connectionHint.setLayoutParams(hp);
        card.body.addView(connectionHint);

        LinearLayout cmd = Ui.row(this);
        cmd.setBackground(Ui.round(0xFF0A0F14, this, 12, Ui.STROKE));
        cmd.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        LinearLayout.LayoutParams cmp = Ui.matchWrap();
        cmp.topMargin = Ui.dp(this, 10);
        cmd.setLayoutParams(cmp);

        commandText = Ui.text(this, "phonecam start", 13f, Ui.ACCENT, Ui.FONT_MONO);
        cmd.addView(commandText, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        IconView copyGlyph = new IconView(this, IconView.COPY);
        copyGlyph.setColor(Ui.TEXT_DIM);
        LinearLayout copyBox = Ui.row(this);
        copyBox.setGravity(Gravity.CENTER);
        copyBox.setBackground(Ui.round(Ui.SURFACE_2, this, 10, 0));
        copyBox.addView(copyGlyph, Ui.lp(Ui.dp(this, 16), Ui.dp(this, 16)));
        copyBox.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        copyBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyCommand();
            }
        });
        cmd.addView(copyBox);
        card.body.addView(cmd);

        card.addLabel("Порт");
        portRow = Ui.chipRow(this);
        portChips = new Ui.Chip[0];
        for (int i = 0; i < PORT_OPTIONS.length; i++) {
            final int v = PORT_OPTIONS[i];
            Ui.Chip chip = Ui.chip(this, String.valueOf(v), new Runnable() {
                @Override
                public void run() {
                    applyPort(v);
                }
            });
            chip.select(v == port);
            Ui.addChip(portRow, chip, i == 0);
            portChips = append(portChips, chip);
        }
        LinearLayout.LayoutParams prp = Ui.matchWrap();
        prp.topMargin = Ui.dp(this, 8);
        View portScroll = Ui.hScroll(this, portRow);
        portScroll.setLayoutParams(prp);
        card.body.addView(portScroll);

        card.addHint("Порт должен совпадать с TCP_PORT в desktop/config.sh.");
        return wrap(card.root);
    }

    private View buildCameraCard() {
        Ui.Card card = Ui.card(this, "Камера", null, IconView.FLIP, false);
        camRow = Ui.chipRow(this);
        backChip = Ui.chip(this, "Основная", new Runnable() {
            @Override
            public void run() {
                applyFacing(false);
            }
        });
        frontChip = Ui.chip(this, "Фронтальная", new Runnable() {
            @Override
            public void run() {
                applyFacing(true);
            }
        });
        backChip.select(!useFront);
        frontChip.select(useFront);
        Ui.addChip(camRow, backChip, true);
        Ui.addChip(camRow, frontChip, false);
        card.add(Ui.hScroll(this, camRow));

        card.addLabel("Подсветка");
        LinearLayout torchRow = Ui.chipRow(this);
        torchChip = Ui.chip(this, "Фонарик", new Runnable() {
            @Override
            public void run() {
                if (!hasFlash) return;
                torchOn = !torchOn;
                refreshTorchChip();
                applyControls();
            }
        });
        Ui.addChip(torchRow, torchChip, true);
        card.add(Ui.hScroll(this, torchRow));

        card.addLabel("Обработка");
        LinearLayout procRow = Ui.chipRow(this);
        procAutoChip = Ui.chip(this, "Максимум", new Runnable() {
            @Override
            public void run() {
                setHqProcessing(true);
            }
        });
        procFastChip = Ui.chip(this, "Быстро", new Runnable() {
            @Override
            public void run() {
                setHqProcessing(false);
            }
        });
        procAutoChip.select(hqProcessing);
        Ui.addChip(procRow, procAutoChip, true);
        Ui.addChip(procRow, procFastChip, false);
        card.add(Ui.hScroll(this, procRow));

        TextView zoomHint = Ui.text(this, "Двумя пальцами по превью — цифровой зум.", 12f, Ui.TEXT_FAINT);
        LinearLayout.LayoutParams zp = Ui.matchWrap();
        zp.topMargin = Ui.dp(this, 10);
        zoomHint.setLayoutParams(zp);
        card.body.addView(zoomHint);
        refreshTorchChip();
        return wrap(card.root);
    }

    private View buildManualCard() {
        Ui.Card card = Ui.card(this, "Ручные настройки", "если автоматика не справляется", IconView.BOLT, false);

        zoomSlider = Ui.slider(this, "Зум", 100, 100, false);
        card.add(zoomSlider.root);
        zoomSlider.bar.setOnSeekBarChangeListener(new Ui.SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                if (!user) return;
                setZoom(1f + p / 100f, false);
            }
        });

        focusSlider = Ui.slider(this, "Фокус", 100, 0, true);
        addSpaced(card, focusSlider.root);
        focusSlider.bar.setOnSeekBarChangeListener(new Ui.SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                focusDiopter = maxFocusDiopter * (p / 100f);
                focusSlider.value.setText(String.format(java.util.Locale.US, "%.1f dpt", focusDiopter));
                applyControls();
            }
        });
        focusSlider.auto.view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                manualFocus = !manualFocus;
                focusSlider.auto.select(!manualFocus);
                focusSlider.bar.setEnabled(manualFocus && maxFocusDiopter > 0f);
                applyControls();
            }
        });

        wbSlider = Ui.slider(this, "Баланс белого", 2000, 5000, true);
        addSpaced(card, wbSlider.root);
        wbSlider.bar.setOnSeekBarChangeListener(new Ui.SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                kelvin = 2000 + p;
                wbSlider.value.setText(String.valueOf(kelvin));
                applyControls();
            }
        });
        wbSlider.auto.view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                manualWb = !manualWb;
                wbSlider.auto.select(!manualWb);
                wbSlider.bar.setEnabled(manualWb);
                applyControls();
            }
        });

        LinearLayout expRow = Ui.row(this);
        expAutoChip = Ui.chip(this, "Экспозиция авто", new Runnable() {
            @Override
            public void run() {
                setManualExp(false);
            }
        });
        expManualChip = Ui.chip(this, "Ручная", new Runnable() {
            @Override
            public void run() {
                setManualExp(true);
            }
        });
        expAutoChip.select(true);
        Ui.addChip(expRow, expAutoChip, true);
        Ui.addChip(expRow, expManualChip, false);
        LinearLayout.LayoutParams erp = Ui.matchWrap();
        erp.topMargin = Ui.dp(this, 14);
        expRow.setLayoutParams(erp);
        card.body.addView(expRow);

        evSlider = Ui.slider(this, "Экспокоррекция", 24, 12, false);
        addSpaced(card, evSlider.root);
        evSlider.bar.setOnSeekBarChangeListener(new Ui.SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                evSteps = p - 12;
                evSlider.value.setText(String.format(java.util.Locale.US, "%+.1f EV", evSteps / 6.0));
                applyControls();
            }
        });

        isoSlider = Ui.slider(this, "ISO", 100, 50, false);
        addSpaced(card, isoSlider.root);
        isoSlider.bar.setOnSeekBarChangeListener(new Ui.SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                if (isoRange == null) return;
                double lo = Math.log(isoRange.getLower());
                double hi = Math.log(isoRange.getUpper());
                isoValue = (int) Math.exp(lo + (hi - lo) * (p / 100.0));
                isoSlider.value.setText(String.valueOf(isoValue));
                applyControls();
            }
        });

        shutterSlider = Ui.slider(this, "Выдержка", 100, 50, false);
        addSpaced(card, shutterSlider.root);
        shutterSlider.bar.setOnSeekBarChangeListener(new Ui.SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                if (shutterRange == null) return;
                long lo = Math.max(1000L, shutterRange.getLower());
                long hi = Math.min(1_000_000_000L, shutterRange.getUpper());
                double v = Math.exp(Math.log(lo) + (Math.log(hi) - Math.log(lo)) * (p / 100.0));
                shutterNs = (long) v;
                shutterSlider.value.setText(H264.shutterLabel(shutterNs));
                applyControls();
            }
        });

        focusSlider.bar.setEnabled(false);
        wbSlider.bar.setEnabled(false);
        isoSlider.bar.setEnabled(false);
        shutterSlider.bar.setEnabled(false);
        evSlider.value.setText("+0.0 EV");
        isoSlider.value.setText(String.valueOf(isoValue));
        shutterSlider.value.setText(H264.shutterLabel(shutterNs));
        focusSlider.value.setText("0.0 dpt");
        wbSlider.value.setText(String.valueOf(kelvin));
        zoomSlider.value.setText("1.0×");
        return wrap(card.root);
    }

    private void addSpaced(Ui.Card card, View v) {
        LinearLayout.LayoutParams p = Ui.matchWrap();
        p.topMargin = Ui.dp(this, 14);
        v.setLayoutParams(p);
        card.body.addView(v);
    }

    private View buildHelpCard() {
        Ui.Card card = Ui.card(this, "Как подключить", "3 шага, ~1 минута", IconView.WIFI, false);
        String[] steps = {
                "1. Включите на телефоне «Отладку по USB» и подключите кабель.",
                "2. На ноутбуке: phonecam start (adb forward + ffmpeg).",
                "3. Камера появится как /dev/video10 в Zoom, Meet, OBS и браузере."
        };
        for (String s : steps) {
            TextView t = Ui.text(this, s, 12.5f, Ui.TEXT_DIM);
            LinearLayout.LayoutParams p = Ui.matchWrap();
            p.topMargin = Ui.dp(this, 10);
            t.setLayoutParams(p);
            card.body.addView(t);
        }
        footerState = Ui.text(this, "", 11.5f, Ui.TEXT_FAINT, Ui.FONT_MONO);
        LinearLayout.LayoutParams fp = Ui.matchWrap();
        fp.topMargin = Ui.dp(this, 14);
        footerState.setLayoutParams(fp);
        card.body.addView(footerState);
        return wrap(card.root);
    }

    private View wrap(View v) {
        LinearLayout holder = Ui.column(this);
        LinearLayout.LayoutParams p = Ui.matchWrap();
        p.topMargin = Ui.dp(this, 14);
        holder.addView(v, p);
        return holder;
    }

    private Ui.Chip[] append(Ui.Chip[] arr, Ui.Chip c) {
        Ui.Chip[] out = new Ui.Chip[arr.length + 1];
        System.arraycopy(arr, 0, out, 0, arr.length);
        out[arr.length] = c;
        return out;
    }

    private String sizeLabel(Size s) {
        if (s.getWidth() >= 3800) return "4K";
        if (s.getWidth() == 2560) return "1440p";
        if (s.getWidth() == 1920) return "1080p";
        if (s.getWidth() == 1280) return "720p";
        if (s.getWidth() == 960) return "540p";
        if (s.getWidth() == 640) return "480p";
        return s.getWidth() + "×" + s.getHeight();
    }

    // ----------------------------------------------------------- действия UI

    private void applySize(int w, int h) {
        if (w == width && h == height) return;
        width = w;
        height = h;
        prefs.setSize(w, h);
        for (Ui.Chip c : resChips) {
            c.select(c.view.getText().toString().equals(sizeLabel(new Size(w, h))));
        }
        updateStats();
        if (streaming) restartPipeline();
    }

    private void applyFps(int v) {
        if (v == fps) return;
        fps = v;
        prefs.setFps(v);
        for (int i = 0; i < fpsChips.length; i++) {
            fpsChips[i].select(FPS_OPTIONS[i] == v);
        }
        pickFpsRange();
        updateStats();
        if (streaming) restartPipeline();
    }

    private void applyMbps(int v) {
        if (v == mbps) return;
        mbps = v;
        prefs.setMbps(v);
        for (int i = 0; i < mbpsChips.length; i++) {
            mbpsChips[i].select(MBPS_OPTIONS[i] == v);
        }
        updateStats();
        if (streaming) restartPipeline();
    }

    private void applyPort(int v) {
        if (v == port) return;
        port = v;
        prefs.setPort(v);
        for (int i = 0; i < portChips.length; i++) {
            portChips[i].select(PORT_OPTIONS[i] == v);
        }
        if (streaming) {
            stopStreaming();
            startStreaming();
        } else {
            updateConnectionUi();
        }
    }

    private void applyFacing(boolean front) {
        if (front == useFront) return;
        useFront = front;
        prefs.setFront(front);
        backChip.select(!front);
        frontChip.select(front);
        String wanted = front ? frontId : backId;
        if (wanted == null) {
            toast("На этом телефоне нет такой камеры");
            useFront = !front;
            backChip.select(!useFront);
            frontChip.select(useFront);
            return;
        }
        cameraId = wanted;
        boolean wasStreaming = streaming;
        if (wasStreaming) stopStreaming();
        closeCamera();
        loadCharacteristics();
        buildQualityChips();
        updateStats();
        startCamera();
        if (wasStreaming) startStreaming();
    }

    private void setManualExp(boolean manual) {
        manualExp = manual;
        expAutoChip.select(!manual);
        expManualChip.select(manual);
        evSlider.bar.setEnabled(!manual);
        isoSlider.bar.setEnabled(manual);
        shutterSlider.bar.setEnabled(manual);
        applyControls();
    }

    private void setHqProcessing(boolean enabled) {
        if (hqProcessing == enabled) return;
        hqProcessing = enabled;
        if (procAutoChip != null) procAutoChip.select(enabled);
        if (procFastChip != null) procFastChip.select(!enabled);
        applyControls();
    }

    private void refreshTorchChip() {
        if (torchChip == null) return;
        if (!hasFlash) {
            torchOn = false;
            torchChip.view.setEnabled(false);
            torchChip.select(false);
            torchChip.view.setText("Фонарик н/д");
            return;
        }
        torchChip.view.setEnabled(true);
        torchChip.select(torchOn);
        torchChip.view.setText(torchOn ? "Фонарик ВКЛ" : "Фонарик");
    }

    private static boolean hasMode(int[] modes, int value) {
        if (modes == null) return false;
        for (int m : modes) {
            if (m == value) return true;
        }
        return false;
    }

    private void setZoom(float value, boolean fromGesture) {
        float clamped = Math.max(1f, Math.min(maxZoom, value));
        zoom = clamped;
        int progress = Math.round((clamped - 1f) * 100f);
        if (zoomSlider != null) {
            if (zoomSlider.bar.getProgress() != progress) zoomSlider.bar.setProgress(progress);
            zoomSlider.value.setText(String.format(java.util.Locale.US, "%.1f×", clamped));
            zoomSlider.bar.setEnabled(maxZoom > 1f);
        }
        applyControls();
    }

    private void copyCommand() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("phonecam", "phonecam start"));
            toast("Команда скопирована");
        } catch (Exception e) {
            toast("Не удалось скопировать");
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void setStatus(String text, int dotColor) {
        if (statusPill == null) return;
        int fill = Ui.SURFACE_2;
        int stroke = Ui.STROKE;
        if (dotColor == Ui.ACCENT) {
            fill = Ui.ACCENT_SOFT;
            stroke = 0xFF1F5C4C;
        } else if (dotColor == Ui.WARN) {
            fill = Ui.WARN_SOFT;
            stroke = 0xFF6B4F19;
        }
        statusPill.set(text, dotColor, fill, stroke);
    }

    private void updateStats() {
        if (overlayRes == null) return;
        overlayRes.set((width + "×" + height), Ui.TEXT_DIM, 0xCC0A0E13, 0x33FFFFFF);
        overlayFps.set(fps + " к/с", Ui.TEXT_DIM, 0xCC0A0E13, 0x33FFFFFF);
        overlayRate.set(H264.bitrateLabel(mbps * 1_000_000), Ui.TEXT_DIM, 0xCC0A0E13, 0x33FFFFFF);
        if (previewBox != null) previewBox.setRatio(height / (float) width);
        updateConnectionUi();
    }

    private void updateConnectionUi() {
        if (connectionTitle == null) return;
        if (!streaming) {
            connectionTitle.setText("Сервер выключен");
            connectionTitle.setTextColor(Ui.TEXT);
            connectionHint.setText("Нажмите «Начать трансляцию», затем на ноутбуке:");
            if (overlayClient != null) {
                overlayClient.set("ожидание", Ui.TEXT_FAINT, 0xCC0A0E13, 0x33FFFFFF);
            }
            setStatus("Готов", Ui.ACCENT);
            footerState.setText("");
            return;
        }
        connectionTitle.setText("Слушаю порт " + port);
        connectionTitle.setTextColor(Ui.ACCENT);
        if (clientAddress != null) {
            connectionHint.setText("Клиент " + clientAddress + " подключён — картинка идёт в ffmpeg.");
            overlayClient.set("клиент подключён", Ui.ACCENT, 0xCC0A0E13, 0x33FFFFFF);
            setStatus("В эфире", Ui.ACCENT);
        } else {
            connectionHint.setText("Жду подключения ffmpeg через adb forward:");
            overlayClient.set("ожидание клиента", Ui.WARN, 0xCC0A0E13, 0x33FFFFFF);
            setStatus("Ожидание", Ui.WARN);
        }
    }

    // ------------------------------------------------------------- камера

    private void startCamera() {
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                initCameras();
                openCameraInternal();
            }
        });
    }

    private void initCameras() {
        try {
            backId = null;
            frontId = null;
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics c = cameraManager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing == null) continue;
                if (facing == CameraCharacteristics.LENS_FACING_FRONT && frontId == null) frontId = id;
                if (facing == CameraCharacteristics.LENS_FACING_BACK && backId == null) backId = id;
            }
            if (backId == null) backId = frontId;
            if (backId == null) {
                toastOnUi("Камеры не найдены");
                return;
            }
            String wanted = useFront ? frontId : backId;
            if (wanted == null) wanted = backId;
            cameraId = wanted;
            loadCharacteristics();
        } catch (Exception e) {
            toastOnUi("Ошибка камеры: " + e.getMessage());
        }
    }

    private void openCameraInternal() {
        if (cameraId == null) return;
        if (cameraDevice != null) {
            if (streaming) startEncoderAndSession();
            return;
        }
        if (opening) return;
        try {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            opening = true;
            cameraManager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    opening = false;
                    cameraDevice = camera;
                    if (streaming) {
                        startEncoderAndSession();
                    } else {
                        createSession(false);
                        maybeAutoStream();
                    }
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    opening = false;
                    camera.close();
                    cameraDevice = null;
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    opening = false;
                    camera.close();
                    cameraDevice = null;
                    toastOnUi("Камера недоступна (код " + error + ")");
                }
            }, camHandler);
        } catch (Exception e) {
            opening = false;
            toastOnUi("Не удалось открыть камеру: " + e.getMessage());
        }
    }

    /** Запуск эфира сразу после старта (так приложение зовёт ноутбук через adb am start). */
    private void maybeAutoStream() {
        if (!autoStart || autoStartDone || streaming) return;
        autoStartDone = true;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                startStreaming();
            }
        });
    }

    private void closeCamera() {
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                closeSessionQuiet();
                if (cameraDevice != null) {
                    try {
                        cameraDevice.close();
                    } catch (Exception ignored) {
                        // камера уже закрыта
                    }
                    cameraDevice = null;
                }
            }
        });
    }

    private void loadCharacteristics() {
        try {
            chars = cameraManager.getCameraCharacteristics(cameraId);
            Float mf = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            maxFocusDiopter = mf == null ? 0f : mf;
            Float mz = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            maxZoom = mz == null ? 1f : mz;
            activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            evRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
            isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
            shutterRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);

            Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            hasFlash = flash != null && flash;
            if (!hasFlash) torchOn = false;
            tonemapModes = chars.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES);
            edgeModes = chars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES);
            nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);
            aberrationModes = chars.get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES);
            hotPixelModes = chars.get(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES);
            shadingModes = chars.get(CameraCharacteristics.SHADING_AVAILABLE_MODES);
            Log.i("PhoneCam", "flash=" + hasFlash
                    + " tonemapHQ=" + hasMode(tonemapModes, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY)
                    + " edgeHQ=" + hasMode(edgeModes, CameraMetadata.EDGE_MODE_HIGH_QUALITY)
                    + " nrHQ=" + hasMode(nrModes, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
                    + " aberrationHQ=" + hasMode(aberrationModes, CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY));

            StreamConfigurationMap map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map == null ? null : map.getOutputSizes(MediaCodec.class);
            supportedSizes = sizes == null ? new Size[0] : sizes;

            if (isoRange != null) {
                isoValue = (int) Math.sqrt((double) isoRange.getLower() * isoRange.getUpper());
            }
            if (shutterRange != null) {
                long lo = Math.max(1000L, shutterRange.getLower());
                long hi = Math.min(1_000_000_000L, shutterRange.getUpper());
                shutterNs = (long) Math.sqrt((double) lo * hi);
            }
            pickFpsRange();
            ensureValidSize();
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    buildQualityChips();
                    updateStats();
                    refreshTorchChip();
                    if (procAutoChip != null) procAutoChip.select(hqProcessing);
                    if (procFastChip != null) procFastChip.select(!hqProcessing);
                    if (zoomSlider != null) {
                        zoomSlider.bar.setEnabled(maxZoom > 1f);
                        zoomSlider.bar.setMax(Math.max(1, Math.round((maxZoom - 1f) * 100f)));
                        zoomSlider.bar.setProgress(0);
                        zoom = 1f;
                    }
                    if (focusSlider != null) {
                        focusSlider.auto.view.setEnabled(maxFocusDiopter > 0f);
                    }
                }
            });
        } catch (Exception ignored) {
            // устройство может не отдавать часть характеристик
        }
    }

    private void pickFpsRange() {
        fpsRange = null;
        try {
            Range<Integer>[] ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            if (ranges == null || ranges.length == 0) return;
            for (Range<Integer> r : ranges) {
                if (r.getUpper() == fps) {
                    if (fpsRange == null || r.getLower() > fpsRange.getLower()) fpsRange = r;
                }
            }
            if (fpsRange == null) {
                int best = Integer.MAX_VALUE;
                for (Range<Integer> r : ranges) {
                    int d = Math.abs(r.getUpper() - fps);
                    if (d < best) {
                        best = d;
                        fpsRange = r;
                    }
                }
            }
        } catch (Exception ignored) {
            fpsRange = null;
        }
    }

    private void ensureValidSize() {
        if (supportedSizes.length == 0) return;
        for (Size s : supportedSizes) {
            if (s.getWidth() == width && s.getHeight() == height) return;
        }
        Size best = null;
        for (Size s : supportedSizes) {
            if (s.getWidth() > 3840 || s.getHeight() > 2160) continue;
            if (best == null || s.getWidth() > best.getWidth()) best = s;
        }
        if (best == null) best = supportedSizes[0];
        width = best.getWidth();
        height = best.getHeight();
        final int w = width;
        final int h = height;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                for (Ui.Chip c : resChips) {
                    c.select(c.view.getText().toString().equals(sizeLabel(new Size(w, h))));
                }
            }
        });
    }

    private List<Size> presetSizes() {
        List<Size> out = new ArrayList<Size>();
        int[][] wanted = {{3840, 2160}, {2560, 1440}, {1920, 1080}, {1280, 720}, {960, 540}, {640, 480}};
        List<Size> sorted = new ArrayList<Size>();
        for (Size s : supportedSizes) sorted.add(s);
        Collections.sort(sorted, new Comparator<Size>() {
            @Override
            public int compare(Size a, Size b) {
                return Long.compare((long) b.getWidth() * b.getHeight(), (long) a.getWidth() * a.getHeight());
            }
        });
        for (int[] w : wanted) {
            for (Size s : sorted) {
                if (s.getWidth() == w[0] && s.getHeight() == w[1]) {
                    out.add(s);
                    break;
                }
            }
        }
        if (out.isEmpty() && !sorted.isEmpty()) out.add(sorted.get(0));
        boolean hasCurrent = false;
        for (Size s : out) {
            if (s.getWidth() == width && s.getHeight() == height) hasCurrent = true;
        }
        if (!hasCurrent) out.add(new Size(width, height));
        return out;
    }

    private void createSession(boolean withEncoder) {
        if (cameraDevice == null) return;
        List<Surface> targets = new ArrayList<Surface>();
        if (previewSurface != null && previewSurface.isValid()) targets.add(previewSurface);
        if (withEncoder && encoderSurface != null) targets.add(encoderSurface);
        if (targets.isEmpty()) return;

        closeSessionQuiet();
        try {
            requestBuilder = cameraDevice.createCaptureRequest(
                    withEncoder ? CameraDevice.TEMPLATE_RECORD : CameraDevice.TEMPLATE_PREVIEW);
            for (Surface s : targets) requestBuilder.addTarget(s);
            applyControlValues(requestBuilder);

            final CaptureRequest.Builder builder = requestBuilder;
            cameraDevice.createCaptureSession(targets, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession s) {
                    session = s;
                    try {
                        session.setRepeatingRequest(builder.build(), null, camHandler);
                    } catch (Exception e) {
                        toastOnUi("Не удалось запустить поток камеры");
                    }
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession s) {
                    session = null;
                    toastOnUi("Камера не сконфигурировалась для " + width + "×" + height
                            + " — попробуйте другое разрешение");
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            streamFailed();
                        }
                    });
                }
            }, camHandler);
        } catch (Exception e) {
            toastOnUi("Ошибка конфигурации камеры: " + e.getMessage());
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    streamFailed();
                }
            });
        }
    }

    private void closeSessionQuiet() {
        if (session != null) {
            try {
                session.stopRepeating();
                session.abortCaptures();
            } catch (Exception ignored) {
                // сессия уже остановлена
            }
            try {
                session.close();
            } catch (Exception ignored) {
                // уже закрыта
            }
            session = null;
        }
    }

    private void applyControlValues(CaptureRequest.Builder b) {
        try {
            b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
            if (fpsRange != null) {
                b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange);
            }
            applyCrop(b);
            applyFocus(b);
            applyWhiteBalance(b);
            applyExposure(b);
            applyTorch(b);
            applyProcessing(b);
        } catch (Exception ignored) {
            // отдельные ключи могут не поддерживаться — тогда остаётся авто
        }
    }

    private void applyTorch(CaptureRequest.Builder b) {
        if (!hasFlash) return;
        b.set(CaptureRequest.FLASH_MODE,
                torchOn ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
    }

    private void applyProcessing(CaptureRequest.Builder b) {
        if (!hqProcessing) return;

        if (hasMode(tonemapModes, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY)) {
            b.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY);
        } else if (hasMode(tonemapModes, CameraMetadata.TONEMAP_MODE_FAST)) {
            b.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_FAST);
        }

        if (hasMode(aberrationModes, CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)) {
            b.set(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                    CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY);
        }

        if (hasMode(edgeModes, CameraMetadata.EDGE_MODE_FAST)) {
            b.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_FAST);
        }
        if (hasMode(nrModes, CameraMetadata.NOISE_REDUCTION_MODE_FAST)) {
            b.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST);
        }
        if (hasMode(hotPixelModes, CameraMetadata.HOT_PIXEL_MODE_FAST)) {
            b.set(CaptureRequest.HOT_PIXEL_MODE, CameraMetadata.HOT_PIXEL_MODE_FAST);
        }
        if (hasMode(shadingModes, CameraMetadata.SHADING_MODE_FAST)) {
            b.set(CaptureRequest.SHADING_MODE, CameraMetadata.SHADING_MODE_FAST);
        }
    }

    private void applyCrop(CaptureRequest.Builder b) {
        if (activeArray == null) return;
        float z = zoom < 1f ? 1f : zoom;
        if (z <= 1.001f) {
            b.set(CaptureRequest.SCALER_CROP_REGION, activeArray);
            return;
        }
        int centerX = activeArray.centerX();
        int centerY = activeArray.centerY();
        int halfW = (int) (activeArray.width() / (2f * z));
        int halfH = (int) (activeArray.height() / (2f * z));
        Rect crop = new Rect(
                Math.max(activeArray.left, centerX - halfW),
                Math.max(activeArray.top, centerY - halfH),
                Math.min(activeArray.right, centerX + halfW),
                Math.min(activeArray.bottom, centerY + halfH));
        b.set(CaptureRequest.SCALER_CROP_REGION, crop);
    }

    private void applyFocus(CaptureRequest.Builder b) {
        if (manualFocus && maxFocusDiopter > 0f) {
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
            b.set(CaptureRequest.LENS_FOCUS_DISTANCE, focusDiopter);
        } else {
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        }
    }

    private void applyWhiteBalance(CaptureRequest.Builder b) {
        if (manualWb) {
            float[] gains = H264.kelvinGains(kelvin);
            b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF);
            b.set(CaptureRequest.COLOR_CORRECTION_MODE,
                    CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX);
            b.set(CaptureRequest.COLOR_CORRECTION_GAINS,
                    new RggbChannelVector(gains[0], 1f, 1f, gains[1]));
        } else {
            b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO);
        }
    }

    private void applyExposure(CaptureRequest.Builder b) {
        if (manualExp) {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs);
            b.set(CaptureRequest.SENSOR_SENSITIVITY, isoValue);
        } else {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            if (evRange != null) {
                int max = evRange.getUpper();
                int val = Math.max(evRange.getLower(), Math.min(max, evSteps / 6));
                b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, val);
            }
        }
    }

    private void applyControls() {
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                if (session == null || requestBuilder == null) return;
                try {
                    applyControlValues(requestBuilder);
                    session.setRepeatingRequest(requestBuilder.build(), null, camHandler);
                } catch (Exception ignored) {
                    // камера может быть занята другим приложением
                }
            }
        });
    }

    // ------------------------------------------------------------- поток

    private void startStreaming() {
        if (streaming) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_PERM);
            return;
        }
        final TcpServer server = new TcpServer(port, new TcpServer.Listener() {
            @Override
            public void onListening(final int p) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        updateConnectionUi();
                    }
                });
            }

            @Override
            public void onClientConnected(final String address) {
                sentParams = false;
                TcpServer server = tcp;
                if (server != null && csd0 != null) {
                    byte[] params = H264.parameterSets(csd0, csd1);
                    if (params != null && server.write(params)) sentParams = true;
                }
                requestSyncFrame();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        clientAddress = address;
                        updateConnectionUi();
                    }
                });
            }

            @Override
            public void onClientDisconnected() {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        clientAddress = null;
                        updateConnectionUi();
                    }
                });
            }

            @Override
            public void onError(final String message) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        toast(message);
                        updateConnectionUi();
                    }
                });
            }
        });
        if (!server.start()) {
            toast("Порт " + port + " занят — выберите другой");
            return;
        }
        tcp = server;
        streaming = true;
        clientAddress = null;
        action.set("Остановить трансляцию", true);
        updateConnectionUi();
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                if (cameraDevice == null) {
                    openCameraInternal();
                } else {
                    startEncoderAndSession();
                }
            }
        });
    }

    private void stopStreaming() {
        if (!streaming) return;
        streaming = false;
        clientAddress = null;
        TcpServer server = tcp;
        tcp = null;
        if (server != null) server.stop();
        action.set("Начать трансляцию", false);
        updateConnectionUi();
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                releaseEncoder();
                if (cameraDevice != null) createSession(false);
            }
        });
    }

    private void streamFailed() {
        streaming = false;
        clientAddress = null;
        if (tcp != null) {
            tcp.stop();
            tcp = null;
        }
        action.set("Начать трансляцию", false);
        updateConnectionUi();
    }

    private void restartPipeline() {
        if (!streaming) return;
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                releaseEncoder();
                if (cameraDevice != null) startEncoderAndSession();
            }
        });
    }

    private void startEncoderAndSession() {
        if (!encoderRunning && !prepareEncoder()) return;
        createSession(true);
    }

    private boolean prepareEncoder() {
        try {
            MediaCodecInfo chosen = null;
            MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            for (MediaCodecInfo info : list.getCodecInfos()) {
                if (!info.isEncoder()) continue;
                for (String type : info.getSupportedTypes()) {
                    if ("video/avc".equalsIgnoreCase(type)) {
                        chosen = info;
                        break;
                    }
                }
                if (chosen != null) break;
            }
            if (chosen == null) {
                toastOnUi("В телефоне нет H.264-энкодера");
                return false;
            }
            encoder = MediaCodec.createByCodecName(chosen.getName());
            MediaFormat format = MediaFormat.createVideoFormat("video/avc", width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, mbps * 1_000_000);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoderSurface = encoder.createInputSurface();
            encoder.start();
            csd0 = null;
            csd1 = null;
            sentParams = false;
            framesPushed = 0;
            bytesPushed = 0;
            statsSince = SystemClock.elapsedRealtime();
            encoderRunning = true;
            drainThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    drainEncoder();
                }
            }, "phonecam-encoder");
            drainThread.start();
            return true;
        } catch (Exception e) {
            toastOnUi("Энкодер не запустился: " + e.getMessage());
            releaseEncoder();
            return false;
        }
    }

    private void releaseEncoder() {
        closeSessionQuiet();
        encoderRunning = false;
        Thread t = drainThread;
        drainThread = null;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(1200);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        MediaCodec codec = encoder;
        encoder = null;
        if (codec != null) {
            try {
                codec.stop();
            } catch (Exception ignored) {
                // кодек уже остановлен
            }
            try {
                codec.release();
            } catch (Exception ignored) {
                // уже освобождён
            }
        }
        if (encoderSurface != null) {
            encoderSurface.release();
            encoderSurface = null;
        }
        sentParams = false;
    }

    private void drainEncoder() {
        MediaCodec codec = encoder;
        if (codec == null) return;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (encoderRunning) {
            try {
                int index = codec.dequeueOutputBuffer(info, 20000);
                if (index == MediaCodec.INFO_TRY_AGAIN_LATER) continue;
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat out = codec.getOutputFormat();
                    csd0 = toBytes(out.getByteBuffer("csd-0"));
                    csd1 = toBytes(out.getByteBuffer("csd-1"));
                    sentParams = false;
                    continue;
                }
                if (index < 0) continue;
                if (info.size > 0) {
                    ByteBuffer buffer = codec.getOutputBuffer(index);
                    if (buffer != null) {
                        byte[] data = new byte[info.size];
                        buffer.position(info.offset);
                        buffer.limit(info.offset + info.size);
                        buffer.get(data);
                        sendFrame(data);
                    }
                }
                codec.releaseOutputBuffer(index, false);
            } catch (Exception e) {
                if (encoderRunning) {
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        }
    }

    private void requestSyncFrame() {
        MediaCodec codec = encoder;
        if (codec == null) return;
        try {
            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            codec.setParameters(params);
        } catch (Exception ignored) {
            // энкодер уже остановлен
        }
    }

    private void sendFrame(byte[] frame) {
        TcpServer server = tcp;
        if (server == null || !server.isClientConnected()) return;
        int sc = H264.startCodeLen(frame);
        boolean avcc = sc == 0;
        boolean key = avcc ? false : H264.containsNal(frame, 5);
        byte[] payload = frame;
        if (avcc) payload = H264.avccToAnnexB(frame);
        if (payload == null) return;
        if (key && !sentParams && csd0 != null) {
            byte[] params = H264.parameterSets(csd0, csd1);
            if (params != null) server.write(params);
            sentParams = true;
        }
        if (server.write(payload)) {
            framesPushed++;
            bytesPushed += payload.length;
            maybeReportRate();
        }
    }

    private void maybeReportRate() {
        long now = SystemClock.elapsedRealtime();
        if (now - statsSince < 2000) return;
        statsSince = now;
        framesPushed = 0;
        bytesPushed = 0;
    }

    private byte[] toBytes(ByteBuffer buffer) {
        if (buffer == null) return null;
        buffer.rewind();
        byte[] out = new byte[buffer.remaining()];
        buffer.get(out);
        return out;
    }

    // ------------------------------------------------------- lifecycle

    private void toastOnUi(final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                toast(msg);
            }
        });
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        previewSurface = holder.getSurface();
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                if (cameraDevice != null) createSession(streaming);
            }
        });
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        previewSurface = holder.getSurface();
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        previewSurface = null;
        camHandler.post(new Runnable() {
            @Override
            public void run() {
                if (cameraDevice == null) return;
                if (streaming && encoderSurface != null) {
                    createSession(true);
                } else {
                    closeSessionQuiet();
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (cameraDevice == null && camHandler != null
                && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERM) return;
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            startCamera();
        } else {
            toast("Без доступа к камере приложение не заработает");
            setStatus("Нет доступа", Ui.DANGER);
        }
    }

    @Override
    public void onBackPressed() {
        if (streaming) {
            final AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Трансляция идёт")
                    .setMessage("Остановить камеру и закрыть PhoneCam?")
                    .setPositiveButton("Остановить", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            stopStreaming();
                            finish();
                        }
                    })
                    .setNegativeButton("Оставить", null)
                    .create();
            dialog.setOnShowListener(new DialogInterface.OnShowListener() {
                @Override
                public void onShow(DialogInterface d) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.DANGER);
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.ACCENT);
                }
            });
            dialog.show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        streaming = false;
        TcpServer server = tcp;
        tcp = null;
        if (server != null) server.stop();
        if (cameraDevice != null) {
            try {
                cameraDevice.close();
            } catch (Exception ignored) {
                // уже закрыта
            }
            cameraDevice = null;
        }
        if (encoder != null) {
            try {
                encoder.stop();
                encoder.release();
            } catch (Exception ignored) {
                // уже освобождён
            }
            encoder = null;
        }
        if (encoderSurface != null) {
            encoderSurface.release();
            encoderSurface = null;
        }
        if (camThread != null) {
            camThread.quitSafely();
        }
    }
}
