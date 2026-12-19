package com.ryuka.kanau_kiryu;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.gms.ads.initialization.InitializationStatus;
import com.google.android.gms.ads.initialization.OnInitializationCompleteListener;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.AdListener;

// Google Play Billing Library API
import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.QueryPurchasesParams;

// Google Play App Update
import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.UpdateAvailability;
import com.google.android.gms.tasks.Task;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity implements PurchasesUpdatedListener {
    private static final String TAG = "MainActivity";
    private static final int REQUEST_CODE_UPDATE = 100;

    // 本番環境設定（2025年最新仕様）
    private static final boolean USE_TEST_ADS = false;
    private static final boolean DEBUG_MODE = false;
    private static final boolean ENABLE_TEST_DEVICE = false;

    // 本番広告ID（最新SDK対応）
    private static final String PROD_BANNER_AD_ID = "ca-app-pub-3409171148853394/1354099176";
    private static final String PROD_INTERSTITIAL_AD_ID = "ca-app-pub-3409171148853394/2108438337";

    // AdMobアプリID（app-ads.txt対応必須）
    private static final String ADMOB_APP_ID = "ca-app-pub-3409171148853394~6749471057";

    // Billing設定
    private static final String PRODUCT_ID = AdRemovalPurchases.PRODUCT_ID;
    private static final String PREFS_NAME = "TarotAppPrefs";
    private static final String KEY_ADS_REMOVED = "ads_removed";
    private static final String KEY_TAP_COUNT = "tap_count";
    private static final String KEY_LAST_INTERSTITIAL = "last_interstitial_time";
    private static final String KEY_FORTUNE_INTERSTITIAL_DATE = "fortune_interstitial_date";
    private static final long INTERSTITIAL_INTERVAL = 2 * 60 * 1000; // 2分間隔

    private WebView webView;
    private TextView tapCountText;
    private TextView intervalText;
    private Button purchaseButton;
    private LinearLayout adContainer;
    private View tapOverlay;
    private AdView admobBannerAdView;
    private InterstitialAd admobInterstitialAd;
    private BillingClient billingClient;
    private final AdRemovalPurchases adRemoval = new AdRemovalPurchases();
    private final Runnable retryPurchases = this::checkExistingPurchases;
    private int billingRetries;
    private boolean queryingPurchases;
    private SharedPreferences prefs;
    private Handler handler;
    private GestureDetector gestureDetector;
    private Runnable intervalUpdateRunnable;

    // App Update
    private AppUpdateManager appUpdateManager;

    private int tapCount = 0;
    private volatile boolean adsRemoved = false;
    private boolean interstitialLoaded = false;
    private boolean fortuneInterstitialShown = false;
    private boolean adMobInitialized = false;
    private long lastInterstitialTime = 0;
    private long lastTapTime = 0;
    private String fortuneInterstitialDate = "";
    private static final long TAP_DEBOUNCE_TIME = 500;

    // 今日の日付を取得
    private String getTodayDateString() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        return sdf.format(new Date());
    }

    // JavaScript Interface Class
    public class WebAppInterface {
        @JavascriptInterface
        public void showFortuneInterstitial() {
            Log.d(TAG, "今日の運勢インタースティシャル要求受信");

            runOnUiThread(() -> {
                if (!adsRemoved && !fortuneInterstitialShown && adMobInitialized) {
                    if (interstitialLoaded && admobInterstitialAd != null) {
                        Log.d(TAG, "今日の運勢インタースティシャル表示開始");
                        fortuneInterstitialShown = true;
                        admobInterstitialAd.show(MainActivity.this);

                        String today = getTodayDateString();
                        fortuneInterstitialDate = today;
                        prefs.edit().putString(KEY_FORTUNE_INTERSTITIAL_DATE, today).apply();
                    } else {
                        Log.d(TAG, "インタースティシャル広告が準備できていません - 再読み込み実行");
                        loadInterstitialAd();

                        // 5秒後に再試行
                        handler.postDelayed(() -> {
                            if (!adsRemoved && !fortuneInterstitialShown && interstitialLoaded && admobInterstitialAd != null) {
                                fortuneInterstitialShown = true;
                                admobInterstitialAd.show(MainActivity.this);
                            }
                        }, 5000);
                    }
                }
            });
        }

        @JavascriptInterface
        public boolean isFortuneInterstitialShown() {
            return fortuneInterstitialShown;
        }

        @JavascriptInterface
        public boolean isAdsRemoved() {
            return adsRemoved;
        }

        @JavascriptInterface
        public boolean isInterstitialLoaded() {
            return interstitialLoaded;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Log.d(TAG, "🔥 タロットアプリ起動開始 - AdMob SDK 24.4.0対応");

        initializeViews();
        initializePreferences();
        initializeGestureDetector();

        // 広告削除済みの場合は広告初期化をスキップ
        if (!adsRemoved) {
            initializeAds();
        } else {
            hideAdContainer();
        }

        initializeBilling();
        initializeAppUpdate();
        setupWebView();
        setupTapDetection();
        startIntervalUpdater();
        updateUI();

        Log.d(TAG, "🔥 タロットアプリ起動完了 - 最新AdMob実装適用");
    }

    private void initializeViews() {
        webView = findViewById(R.id.webView);
        tapCountText = findViewById(R.id.tapCountText);
        intervalText = findViewById(R.id.intervalText);
        purchaseButton = findViewById(R.id.purchaseButton);
        adContainer = findViewById(R.id.adContainer);
        tapOverlay = findViewById(R.id.tapOverlay);
        handler = new Handler(Looper.getMainLooper());

        Log.d(TAG, "ビュー初期化完了");
    }

    private void initializePreferences() {
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        adsRemoved = prefs.getBoolean(KEY_ADS_REMOVED, false);
        tapCount = prefs.getInt(KEY_TAP_COUNT, 0);
        lastInterstitialTime = prefs.getLong(KEY_LAST_INTERSTITIAL, 0);
        fortuneInterstitialDate = prefs.getString(KEY_FORTUNE_INTERSTITIAL_DATE, "");

        Log.d(TAG, "設定読み込み完了 - 広告削除: " + adsRemoved + ", タップ数: " + tapCount);
    }

    private void initializeGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                handleSingleTap();
                return true;
            }

            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }
        });
    }

    private void setupTapDetection() {
        // WebViewに直接タッチリスナーを設定
        if (webView != null) {
            webView.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    gestureDetector.onTouchEvent(event);

                    if (event.getAction() == MotionEvent.ACTION_UP) {
                        handleSingleTap();
                    }

                    return false;
                }
            });
        }

        if (tapOverlay != null) {
            tapOverlay.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    gestureDetector.onTouchEvent(event);

                    if (event.getAction() == MotionEvent.ACTION_UP) {
                        handleSingleTap();
                    }

                    if (webView != null) {
                        webView.onTouchEvent(event);
                    }
                    return true;
                }
            });
        }
    }

    private void startIntervalUpdater() {
        intervalUpdateRunnable = new Runnable() {
            @Override
            public void run() {
                updateIntervalDisplay();
                if (!adsRemoved) {
                    handler.postDelayed(this, 1000); // 1秒ごとに更新
                }
            }
        };
        handler.post(intervalUpdateRunnable);
    }

    private void updateIntervalDisplay() {
        if (adsRemoved) {
            if (intervalText != null) intervalText.setVisibility(View.GONE);
            return;
        }

        long currentTime = System.currentTimeMillis();
        long timeSinceLastInterstitial = currentTime - lastInterstitialTime;

        if (timeSinceLastInterstitial < INTERSTITIAL_INTERVAL) {
            long remainingTime = (INTERSTITIAL_INTERVAL - timeSinceLastInterstitial) / 1000;
            if (intervalText != null) {
                intervalText.setText(remainingTime + "秒");
                intervalText.setVisibility(View.VISIBLE);
                intervalText.setBackgroundColor(0xFFFFE0E0); // 薄い赤
                intervalText.setTextColor(0xFF666666);
            }
        } else {
            if (tapCount >= 8) { // 8タップ以上で準備完了表示
                if (intervalText != null) {
                    intervalText.setText("準備OK");
                    intervalText.setVisibility(View.VISIBLE);
                    intervalText.setBackgroundColor(0xFFE0FFE0); // 薄い緑
                    intervalText.setTextColor(0xFF006600);
                }
            } else {
                if (intervalText != null) intervalText.setVisibility(View.GONE);
            }
        }
    }

    private void handleSingleTap() {
        long currentTime = System.currentTimeMillis();

        if (currentTime - lastTapTime < TAP_DEBOUNCE_TIME) {
            Log.d(TAG, "連続タップ無視 (デバウンス)");
            return;
        }

        lastTapTime = currentTime;
        incrementTapCount();
    }

    private void initializeAppUpdate() {
        appUpdateManager = AppUpdateManagerFactory.create(this);
        checkForAppUpdate();
    }

    private void checkForAppUpdate() {
        Task<AppUpdateInfo> appUpdateInfoTask = appUpdateManager.getAppUpdateInfo();

        appUpdateInfoTask.addOnSuccessListener(appUpdateInfo -> {
            if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                    && appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {

                Log.d(TAG, "アプリ更新が利用可能です");
                startImmediateUpdate(appUpdateInfo);
            }
        }).addOnFailureListener(e -> {
            Log.e(TAG, "アプリ更新チェックエラー: " + e.getMessage());
        });
    }

    private void startImmediateUpdate(AppUpdateInfo appUpdateInfo) {
        try {
            appUpdateManager.startUpdateFlowForResult(
                    appUpdateInfo,
                    AppUpdateType.IMMEDIATE,
                    this,
                    REQUEST_CODE_UPDATE
            );
        } catch (Exception e) {
            Log.e(TAG, "アプリ更新開始エラー: " + e.getMessage());
        }
    }

    private void initializeAds() {
        if (adsRemoved) {
            Log.d(TAG, "広告は削除済みです");
            hideAdContainer();
            return;
        }

        Log.d(TAG, "🔥 AdMob SDK 24.4.0 初期化開始");

        // テストデバイス設定（本番では無効）
        if (ENABLE_TEST_DEVICE) {
            List<String> testDeviceIds = Arrays.asList("EMULATOR", AdRequest.DEVICE_ID_EMULATOR);
            RequestConfiguration configuration = new RequestConfiguration.Builder()
                    .setTestDeviceIds(testDeviceIds)
                    .build();
            MobileAds.setRequestConfiguration(configuration);
        }

        // AdMob初期化（最新SDK仕様）
        MobileAds.initialize(this, new OnInitializationCompleteListener() {
            @Override
            public void onInitializationComplete(InitializationStatus initializationStatus) {
                adMobInitialized = true;
                Log.d(TAG, "✅ AdMob SDK 24.4.0 初期化完了");
                Log.d(TAG, "初期化ステータス: " + initializationStatus.toString());

                // 初期化完了後、広告を読み込み（最適化された遅延）
                handler.postDelayed(() -> {
                    loadBannerAd();
                    loadInterstitialAd();
                }, 2000);
            }
        });
    }

    private void loadBannerAd() {
        if (adsRemoved || !adMobInitialized) {
            Log.d(TAG, "バナー広告読み込みスキップ - 削除済み: " + adsRemoved + ", 初期化: " + adMobInitialized);
            return;
        }

        if (adContainer == null) {
            Log.e(TAG, "adContainer が null です");
            return;
        }

        try {
            Log.d(TAG, "🔥 AdMob バナー広告読み込み開始（SDK 24.4.0）");

            // 既存の広告ビューを削除
            if (admobBannerAdView != null) {
                admobBannerAdView.destroy();
                admobBannerAdView = null;
            }

            admobBannerAdView = new AdView(this);
            admobBannerAdView.setAdUnitId(PROD_BANNER_AD_ID);
            admobBannerAdView.setAdSize(com.google.android.gms.ads.AdSize.BANNER);

            admobBannerAdView.setAdListener(new AdListener() {
                @Override
                public void onAdLoaded() {
                    Log.d(TAG, "✅ バナー広告読み込み成功（SDK 24.4.0）");

                    runOnUiThread(() -> {
                        if (adContainer != null && !adsRemoved) {
                            adContainer.removeAllViews();
                            adContainer.addView(admobBannerAdView);
                            adContainer.setVisibility(View.VISIBLE);
                            Log.d(TAG, "✅ バナー広告表示完了");
                        }
                    });
                }

                @Override
                public void onAdFailedToLoad(LoadAdError loadAdError) {
                    Log.e(TAG, "❌ バナー広告読み込み失敗: " + loadAdError.getMessage());
                    Log.e(TAG, "エラーコード: " + loadAdError.getCode());
                    Log.e(TAG, "エラードメイン: " + loadAdError.getDomain());

                    // エラーコード3（No Fill）の詳細ログ
                    if (loadAdError.getCode() == 3) {
                        Log.w(TAG, "⚠️ No Fill エラー - 広告在庫なし。app-ads.txt設定とAdMob Console審査状況を確認してください");
                    }

                    // 30秒後に再試行
                    handler.postDelayed(() -> {
                        if (!adsRemoved && adMobInitialized) {
                            loadBannerAd();
                        }
                    }, 30000);
                }

                @Override
                public void onAdClicked() {
                    Log.d(TAG, "バナー広告クリック");
                }

                @Override
                public void onAdOpened() {
                    Log.d(TAG, "バナー広告オープン");
                }

                @Override
                public void onAdClosed() {
                    Log.d(TAG, "バナー広告クローズ");
                }
            });

            AdRequest adRequest = new AdRequest.Builder().build();
            Log.d(TAG, "バナー広告リクエスト送信（本番ID: " + PROD_BANNER_AD_ID + "）");
            admobBannerAdView.loadAd(adRequest);

        } catch (Exception e) {
            Log.e(TAG, "バナー広告読み込みエラー: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void loadInterstitialAd() {
        if (adsRemoved || !adMobInitialized) {
            Log.d(TAG, "インタースティシャル広告読み込みスキップ");
            return;
        }

        try {
            Log.d(TAG, "🔥 AdMob インタースティシャル広告読み込み開始（SDK 24.4.0）");

            interstitialLoaded = false;

            AdRequest adRequest = new AdRequest.Builder().build();

            InterstitialAd.load(this, PROD_INTERSTITIAL_AD_ID, adRequest,
                    new InterstitialAdLoadCallback() {
                        @Override
                        public void onAdLoaded(InterstitialAd interstitialAd) {
                            admobInterstitialAd = interstitialAd;
                            interstitialLoaded = true;

                            Log.d(TAG, "✅ インタースティシャル広告読み込み完了（SDK 24.4.0）");

                            admobInterstitialAd.setFullScreenContentCallback(new FullScreenContentCallback(){
                                @Override
                                public void onAdDismissedFullScreenContent() {
                                    Log.d(TAG, "インタースティシャル広告終了");
                                    admobInterstitialAd = null;
                                    interstitialLoaded = false;

                                    // 新しい広告を読み込み
                                    handler.postDelayed(() -> {
                                        if (!adsRemoved && adMobInitialized) {
                                            loadInterstitialAd();
                                        }
                                    }, 30000);
                                }

                                @Override
                                public void onAdShowedFullScreenContent() {
                                    Log.d(TAG, "🎯 インタースティシャル広告表示（SDK 24.4.0）");
                                }

                                @Override
                                public void onAdFailedToShowFullScreenContent(com.google.android.gms.ads.AdError adError) {
                                    Log.e(TAG, "インタースティシャル広告表示失敗: " + adError.getMessage());
                                    admobInterstitialAd = null;
                                    interstitialLoaded = false;
                                }
                            });
                        }

                        @Override
                        public void onAdFailedToLoad(LoadAdError loadAdError) {
                            Log.e(TAG, "❌ インタースティシャル広告読み込み失敗: " + loadAdError.getMessage());
                            Log.e(TAG, "エラーコード: " + loadAdError.getCode());
                            Log.e(TAG, "エラードメイン: " + loadAdError.getDomain());

                            // エラーコード3（No Fill）の詳細ログ
                            if (loadAdError.getCode() == 3) {
                                Log.w(TAG, "⚠️ No Fill エラー - インタースティシャル広告在庫なし");
                            }

                            admobInterstitialAd = null;
                            interstitialLoaded = false;

                            // 60秒後に再試行
                            handler.postDelayed(() -> {
                                if (!adsRemoved && adMobInitialized) {
                                    loadInterstitialAd();
                                }
                            }, 60000);
                        }
                    });
        } catch (Exception e) {
            Log.e(TAG, "インタースティシャル広告読み込みエラー: " + e.getMessage());
            interstitialLoaded = false;
        }
    }

    private void initializeBilling() {
        Log.d(TAG, "💰 Billing Library v9 初期化開始");
        billingClient = BillingClient.newBuilder(this)
                .setListener(this)
                .enableAutoServiceReconnection()
                .enablePendingPurchases(
                        PendingPurchasesParams.newBuilder()
                                .enableOneTimeProducts()
                                .build()
                )
                .build();

        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult billingResult) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                        checkExistingPurchases();
                    } else {
                        retryBilling("初期接続", billingResult);
                    }
                });
            }

            @Override
            public void onBillingServiceDisconnected() {
                Log.w(TAG, "Billing接続切断");
            }
        });
    }

    private void queryProductDetails() {
        if (adsRemoved) {
            Log.d(TAG, "広告削除済み - 商品詳細取得スキップ");
            return;
        }

        // ProductDetails API
        List<QueryProductDetailsParams.Product> productList = new ArrayList<>();
        productList.add(
                QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
        );

        QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(productList)
                .build();

        billingClient.queryProductDetailsAsync(params, (billingResult, queryProductDetailsResult) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                for (ProductDetails productDetails : queryProductDetailsResult.getProductDetailsList()) {
                    if (PRODUCT_ID.equals(productDetails.getProductId())) {
                        ProductDetails.OneTimePurchaseOfferDetails offer = productDetails.getOneTimePurchaseOfferDetails();
                        if (offer == null) {
                            Log.w(TAG, "広告削除の購入可能な価格がありません");
                            continue;
                        }
                        runOnUiThread(() -> {
                            if (!isDestroyed() && !adsRemoved && purchaseButton != null) {
                                purchaseButton.setText("広告削除 " + offer.getFormattedPrice());
                                purchaseButton.setEnabled(true);
                                purchaseButton.setVisibility(View.VISIBLE);
                                purchaseButton.setOnClickListener(v -> launchBillingFlow(productDetails, offer.getOfferToken()));
                                Log.d(TAG, "✅ 購入ボタン表示完了");
                            }
                        });
                        break;
                    }
                }
            } else {
                runOnUiThread(() -> retryBilling("商品詳細取得", billingResult));
            }
        });
    }

    private void checkExistingPurchases() {
        if (isDestroyed() || queryingPurchases) return;
        queryingPurchases = true;
        QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build();

        billingClient.queryPurchasesAsync(params, (result, purchases) -> runOnUiThread(() -> {
            queryingPurchases = false;
            if (isDestroyed()) return;
            if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                retryBilling("購入照会", result);
                return;
            }
            for (Purchase purchase : purchases) handlePurchase(purchase);
            if (!adsRemoved && !purchaseButton.isEnabled()) queryProductDetails();
        }));
    }

    private void retryBilling(String operation, BillingResult result) {
        int code = result.getResponseCode();
        long delay = AdRemovalPurchases.retryDelayMillis(code, billingRetries);
        Log.w(TAG, operation + "失敗 code=" + code + " 再照会までのミリ秒=" + delay);
        if (delay > 0 && !isDestroyed()) {
            billingRetries++;
            handler.removeCallbacks(retryPurchases);
            handler.postDelayed(retryPurchases, delay);
        }
    }

    private void launchBillingFlow(ProductDetails productDetails, String offerToken) {
        Log.d(TAG, "💰 購入フロー開始（v9 API）");
        BillingFlowParams.ProductDetailsParams.Builder product =
                BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(productDetails);
        if (offerToken != null && !offerToken.isEmpty()) product.setOfferToken(offerToken);
        BillingFlowParams billingFlowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Arrays.asList(product.build()))
                .build();

        BillingResult billingResult = billingClient.launchBillingFlow(this, billingFlowParams);
        if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            checkExistingPurchases();
        } else if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            Log.e(TAG, "❌ 購入フロー開始失敗: " + billingResult.getDebugMessage());
        }
    }

    @Override
    public void onPurchasesUpdated(BillingResult billingResult, List<Purchase> purchases) {
        runOnUiThread(() -> {
            if (isDestroyed()) return;
            int code = billingResult.getResponseCode();
            if (code == BillingClient.BillingResponseCode.OK && purchases != null) {
                for (Purchase purchase : purchases) handlePurchase(purchase);
            } else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
                checkExistingPurchases();
            } else if (code == BillingClient.BillingResponseCode.USER_CANCELED) {
                Log.d(TAG, "購入がキャンセルされました");
            } else {
                retryBilling("購入状態の更新", billingResult);
            }
        });
    }

    private void handlePurchase(Purchase purchase) {
        String token = purchase.getPurchaseToken();
        AdRemovalPurchases.Action action = adRemoval.receive(purchase.getProducts(),
                purchase.getPurchaseState(), token, purchase.isAcknowledged());
        if (action == AdRemovalPurchases.Action.IGNORE) return;

        // 端末側の付与と Play 側の承認は別。広告が既に消えていても未承認なら送信する。
        if (!adsRemoved) {
            adsRemoved = true;
            prefs.edit().putBoolean(KEY_ADS_REMOVED, true).apply();
            hideAds();
            updateUI();
            Toast.makeText(this, "🎉 広告を削除しました！", Toast.LENGTH_LONG).show();
        }
        if (action != AdRemovalPurchases.Action.GRANT_AND_ACKNOWLEDGE) return;

        AcknowledgePurchaseParams params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(token)
                .build();
        billingClient.acknowledgePurchase(params, result -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                Log.i(TAG, "広告削除の購入承認完了");
                billingRetries = 0;
                handler.removeCallbacks(retryPurchases);
            } else {
                adRemoval.acknowledgementFailed(token);
                retryBilling("購入承認", result);
            }
        }));
    }

    private void hideAds() {
        hideAdContainer();
        if (admobBannerAdView != null) {
            admobBannerAdView.destroy();
            admobBannerAdView = null;
        }
        if (admobInterstitialAd != null) {
            admobInterstitialAd = null;
        }
        interstitialLoaded = false;
        Log.d(TAG, "広告非表示完了");
    }

    private void hideAdContainer() {
        if (adContainer != null) {
            adContainer.removeAllViews();
            adContainer.setVisibility(View.GONE);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 0);
            adContainer.setLayoutParams(params);
        }
    }

    private void setupWebView() {
        if (webView == null) {
            Log.e(TAG, "WebView が null です");
            return;
        }

        Log.d(TAG, "🌐 WebView初期化開始");
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setLoadWithOverviewMode(true);
        webView.getSettings().setUseWideViewPort(true);

        webView.addJavascriptInterface(new WebAppInterface(), "Android");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (isInternalUrl(url)) {
                    return false;
                } else {
                    openExternalUrl(url);
                    return true;
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                Log.d(TAG, "WebViewページ読み込み完了: " + url);
            }
        });

        webView.loadUrl("https://etarot.netlify.app/");
        Log.d(TAG, "Netlifyタロットサイト読み込み開始");
    }

    private boolean isInternalUrl(String url) {
        return url != null && (
                url.startsWith("https://etarot.netlify.app/") ||
                        url.startsWith("https://tarot.kanau-kiryu.com/") ||
                        url.startsWith("https://etarot6.vercel.app/") ||
                        url.startsWith("http://localhost") ||
                        url.startsWith("file://")
        );
    }

    private void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Log.d(TAG, "外部ブラウザでURL開く: " + url);
        } catch (Exception e) {
            Log.e(TAG, "外部ブラウザ起動エラー: " + e.getMessage());
            Toast.makeText(this, "ブラウザを開けませんでした", Toast.LENGTH_SHORT).show();
        }
    }

    private void incrementTapCount() {
        if (adsRemoved) {
            Log.d(TAG, "広告削除済み - タップカウント無効");
            return;
        }

        tapCount++;
        prefs.edit().putInt(KEY_TAP_COUNT, tapCount).apply();
        updateUI();

        Log.d(TAG, "✅ 正確なタップカウント: " + tapCount + "/10");

        if (tapCount >= 10) {
            long currentTime = System.currentTimeMillis();
            if (currentTime - lastInterstitialTime >= INTERSTITIAL_INTERVAL) {
                showInterstitialAd();
                lastInterstitialTime = currentTime;
                prefs.edit().putLong(KEY_LAST_INTERSTITIAL, lastInterstitialTime).apply();
            } else {
                long remainingTime = (INTERSTITIAL_INTERVAL - (currentTime - lastInterstitialTime)) / 1000;
                Log.d(TAG, "インターバル中: あと " + remainingTime + " 秒");
            }

            // タップカウントリセット
            tapCount = 0;
            prefs.edit().putInt(KEY_TAP_COUNT, 0).apply();
            updateUI();
        }
    }

    private void showInterstitialAd() {
        if (adsRemoved || !adMobInitialized) {
            return;
        }

        if (interstitialLoaded && admobInterstitialAd != null) {
            Log.d(TAG, "🎯 インタースティシャル広告表示開始（SDK 24.4.0）");
            admobInterstitialAd.show(this);
        } else {
            Log.d(TAG, "インタースティシャル広告が準備できていません");
        }
    }

    private void updateUI() {
        runOnUiThread(() -> {
            if (adsRemoved) {
                // 広告削除済みの場合 - すべてのUI要素を非表示
                hideAdContainer();
                if (purchaseButton != null) purchaseButton.setVisibility(View.GONE);
                if (tapOverlay != null) tapOverlay.setVisibility(View.GONE);
                if (intervalText != null) intervalText.setVisibility(View.GONE);
                if (tapCountText != null) tapCountText.setVisibility(View.GONE);
                Log.d(TAG, "広告削除済みUI更新完了");
            } else {
                // 広告表示中の場合
                if (tapCountText != null) {
                    tapCountText.setText("タップ数: " + tapCount + "/10");
                    tapCountText.setVisibility(View.VISIBLE);
                }
                if (purchaseButton != null) purchaseButton.setVisibility(View.VISIBLE);
                if (adContainer != null) adContainer.setVisibility(View.VISIBLE);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "アプリ再開");

        // 保留からの決済完了や、前回終了時に承認できなかった購入を取り直す。
        if (billingClient != null && billingClient.getConnectionState() != BillingClient.ConnectionState.CONNECTING) {
            billingRetries = 0;
            handler.removeCallbacks(retryPurchases);
            checkExistingPurchases();
        }

        // 今日の運勢インタースティシャル表示状態をリセット
        String today = getTodayDateString();
        if (!today.equals(fortuneInterstitialDate)) {
            fortuneInterstitialShown = false;
        }

        // 広告が削除されていない場合のみ広告を再開
        if (!adsRemoved && admobBannerAdView != null) {
            admobBannerAdView.resume();
        }

        // App Update チェック
        if (appUpdateManager != null) {
            appUpdateManager.getAppUpdateInfo().addOnSuccessListener(appUpdateInfo -> {
                if (appUpdateInfo.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    try {
                        appUpdateManager.startUpdateFlowForResult(
                                appUpdateInfo,
                                AppUpdateType.IMMEDIATE,
                                this,
                                REQUEST_CODE_UPDATE
                        );
                    } catch (Exception e) {
                        Log.e(TAG, "アプリ更新再開エラー: " + e.getMessage());
                    }
                }
            });
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!adsRemoved && admobBannerAdView != null) {
            admobBannerAdView.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "🔥 アプリ終了処理開始");

        // インターバル更新を停止
        if (intervalUpdateRunnable != null) {
            handler.removeCallbacks(intervalUpdateRunnable);
        }

        if (admobBannerAdView != null) {
            admobBannerAdView.destroy();
        }

        if (billingClient != null) {
            billingClient.endConnection();
        }

        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }

        Log.d(TAG, "🔥 アプリ終了処理完了 - AdMob SDK 24.4.0");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_CODE_UPDATE) {
            if (resultCode != RESULT_OK) {
                Log.d(TAG, "アプリ更新が完了しませんでした");
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
