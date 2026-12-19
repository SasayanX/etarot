package com.ryuka.kanau_kiryu;

import com.android.billingclient.api.BillingClient.BillingResponseCode;
import com.android.billingclient.api.Purchase;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 購入通知と復元照会が重なっても、同じ購入の承認は一度だけ送る。メインスレッド専用。 */
final class AdRemovalPurchases {
    static final String PRODUCT_ID = "remove_ads";
    enum Action { IGNORE, GRANT_ONLY, GRANT_AND_ACKNOWLEDGE }

    private final Set<String> pendingOrAcknowledged = new HashSet<>();

    Action receive(List<String> products, int state, String token, boolean acknowledged) {
        if (state != Purchase.PurchaseState.PURCHASED || !products.contains(PRODUCT_ID)
                || token == null || token.isEmpty()) {
            return Action.IGNORE;
        }
        boolean firstNotification = pendingOrAcknowledged.add(token);
        return firstNotification && !acknowledged ? Action.GRANT_AND_ACKNOWLEDGE : Action.GRANT_ONLY;
    }

    void acknowledgementFailed(String token) {
        pendingOrAcknowledged.remove(token);
    }

    // 再送の前には必ず Google Play の所有状態を再照会する。
    static long retryDelayMillis(int code, int retries) {
        if (retries >= 3) return 0;
        switch (code) {
            case BillingResponseCode.NETWORK_ERROR:
            case BillingResponseCode.SERVICE_DISCONNECTED:
            case BillingResponseCode.SERVICE_UNAVAILABLE:
            case BillingResponseCode.ERROR:
            case BillingResponseCode.ITEM_NOT_OWNED:
                return 2000L << retries;
            default:
                return 0;
        }
    }
}
