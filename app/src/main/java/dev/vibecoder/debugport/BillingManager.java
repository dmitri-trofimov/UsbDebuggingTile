package dev.vibecoder.debugport;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ConsumeParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages Google Play In-App Billing for optional developer support ("Buy me a coffee").
 * Handles asynchronous connection, localized product details querying, and consuming
 * purchases so tips can be made multiple times.
 */
public class BillingManager implements PurchasesUpdatedListener {

    private static final String TAG = "BillingManager";

    public static final String PRODUCT_COFFEE_SMALL = "tip_coffee_small";
    public static final String PRODUCT_COFFEE_MEDIUM = "tip_coffee_medium";
    public static final String PRODUCT_COFFEE_LARGE = "tip_coffee_large";

    public interface BillingCallback {
        void onProductsLoaded(@NonNull Map<String, ProductDetails> products);
        void onPurchaseSuccess(@NonNull Purchase purchase);
        void onPurchasePending(@NonNull Purchase purchase);
        void onBillingError(int responseCode, @NonNull String message);
    }

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BillingClient billingClient;
    private BillingCallback callback;
    private final Map<String, ProductDetails> productDetailsMap = new HashMap<>();
    private boolean isConnecting = false;

    public BillingManager(@NonNull Context context, @Nullable BillingCallback callback) {
        this.appContext = context.getApplicationContext();
        this.callback = callback;
        initBillingClient();
    }

    public void setCallback(@Nullable BillingCallback callback) {
        this.callback = callback;
    }

    private void initBillingClient() {
        PendingPurchasesParams pendingParams = PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build();

        billingClient = BillingClient.newBuilder(appContext)
                .setListener(this)
                .enablePendingPurchases(pendingParams)
                .build();
    }

    public void startConnection() {
        if (billingClient == null) {
            initBillingClient();
        }
        if (billingClient.isReady()) {
            queryProductDetails();
            return;
        }
        if (isConnecting) {
            return;
        }

        isConnecting = true;
        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult billingResult) {
                isConnecting = false;
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    Log.d(TAG, "Google Play Billing setup successful");
                    consumePendingPurchases();
                    queryProductDetails();
                } else {
                    Log.w(TAG, "Billing setup failed: " + billingResult.getDebugMessage());
                    notifyError(billingResult.getResponseCode(), billingResult.getDebugMessage());
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                isConnecting = false;
                Log.d(TAG, "Google Play Billing service disconnected");
            }
        });
    }

    private void queryProductDetails() {
        if (billingClient == null || !billingClient.isReady()) {
            return;
        }

        List<QueryProductDetailsParams.Product> productList = new ArrayList<>();
        productList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_COFFEE_SMALL)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());
        productList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_COFFEE_MEDIUM)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());
        productList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_COFFEE_LARGE)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());

        QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(productList)
                .build();

        billingClient.queryProductDetailsAsync(params, (billingResult, productDetailsList) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK && productDetailsList != null) {
                productDetailsMap.clear();
                for (ProductDetails details : productDetailsList) {
                    productDetailsMap.put(details.getProductId(), details);
                }
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onProductsLoaded(new HashMap<>(productDetailsMap));
                    }
                });
            } else {
                Log.w(TAG, "Query product details failed: " + billingResult.getDebugMessage());
                notifyError(billingResult.getResponseCode(), billingResult.getDebugMessage());
            }
        });
    }

    private void consumePendingPurchases() {
        if (billingClient == null || !billingClient.isReady()) return;

        QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build();

        billingClient.queryPurchasesAsync(params, (billingResult, purchases) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null) {
                for (Purchase purchase : purchases) {
                    if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                        consumePurchase(purchase);
                    }
                }
            }
        });
    }

    public boolean launchPurchaseFlow(@NonNull Activity activity, @NonNull String productId) {
        if (billingClient == null || !billingClient.isReady()) {
            startConnection();
            notifyError(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED, "Billing service not ready");
            return false;
        }

        ProductDetails details = productDetailsMap.get(productId);
        if (details == null) {
            queryProductDetails();
            notifyError(BillingClient.BillingResponseCode.ITEM_UNAVAILABLE, "Product details not loaded yet");
            return false;
        }

        BillingFlowParams.ProductDetailsParams productDetailsParams =
                BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build();

        BillingFlowParams flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(productDetailsParams))
                .build();

        BillingResult result = billingClient.launchBillingFlow(activity, flowParams);
        return result.getResponseCode() == BillingClient.BillingResponseCode.OK;
    }

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult billingResult, @Nullable List<Purchase> purchases) {
        int responseCode = billingResult.getResponseCode();
        if (responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (Purchase purchase : purchases) {
                handlePurchase(purchase);
            }
        } else if (responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
            Log.d(TAG, "Purchase cancelled by user");
        } else {
            Log.w(TAG, "Purchase failed: code=" + responseCode + ", msg=" + billingResult.getDebugMessage());
            notifyError(responseCode, billingResult.getDebugMessage());
        }
    }

    private void handlePurchase(@NonNull Purchase purchase) {
        if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
            consumePurchase(purchase);
        } else if (purchase.getPurchaseState() == Purchase.PurchaseState.PENDING) {
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onPurchasePending(purchase);
                }
            });
        }
    }

    private void consumePurchase(@NonNull Purchase purchase) {
        ConsumeParams consumeParams = ConsumeParams.newBuilder()
                .setPurchaseToken(purchase.getPurchaseToken())
                .build();

        billingClient.consumeAsync(consumeParams, (billingResult, purchaseToken) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onPurchaseSuccess(purchase);
                    }
                });
            } else {
                Log.w(TAG, "Failed to consume purchase: " + billingResult.getDebugMessage());
            }
        });
    }

    private void notifyError(int code, @NonNull String message) {
        mainHandler.post(() -> {
            if (callback != null) {
                callback.onBillingError(code, message);
            }
        });
    }

    @Nullable
    public ProductDetails getProductDetails(@NonNull String productId) {
        return productDetailsMap.get(productId);
    }

    public boolean isReady() {
        return billingClient != null && billingClient.isReady();
    }

    public void destroy() {
        if (billingClient != null) {
            try {
                if (billingClient.isReady()) {
                    billingClient.endConnection();
                }
            } catch (Exception e) {
                Log.w(TAG, "Error ending billing connection", e);
            }
            billingClient = null;
        }
        callback = null;
    }
}
