package com.ryuka.kanau_kiryu;

import static com.android.billingclient.api.Purchase.PurchaseState.PENDING;
import static com.android.billingclient.api.Purchase.PurchaseState.PURCHASED;
import static com.ryuka.kanau_kiryu.AdRemovalPurchases.Action.*;
import static org.junit.Assert.assertEquals;

import com.android.billingclient.api.BillingClient.BillingResponseCode;

import org.junit.Test;
import java.util.Collections;
import java.util.List;

public class AdRemovalPurchasesTest {
    private final AdRemovalPurchases purchases = new AdRemovalPurchases();
    private final List<String> product = Collections.singletonList("remove_ads");

    @Test public void pendingDoesNotGrantOrBlockLaterPayment() {
        assertEquals(IGNORE, purchases.receive(product, PENDING, "a", false));
        assertEquals(GRANT_AND_ACKNOWLEDGE, purchases.receive(product, PURCHASED, "a", false));
    }

    @Test public void ignoresUnrelatedAndInvalidPurchases() {
        assertEquals(IGNORE, purchases.receive(Collections.singletonList("other"), PURCHASED, "a", false));
        assertEquals(IGNORE, purchases.receive(product, PURCHASED, "", false));
        assertEquals(IGNORE, purchases.receive(product, PURCHASED, null, false));
    }

    @Test public void restoresWithoutSendingAnAcknowledgementTwice() {
        assertEquals(GRANT_ONLY, purchases.receive(product, PURCHASED, "a", true));
        assertEquals(GRANT_ONLY, purchases.receive(product, PURCHASED, "a", false));
    }

    @Test public void handlesOverlappingQueriesAndRetriesAfterFailure() {
        assertEquals(GRANT_AND_ACKNOWLEDGE, purchases.receive(product, PURCHASED, "a", false));
        assertEquals(GRANT_ONLY, purchases.receive(product, PURCHASED, "a", false));
        purchases.acknowledgementFailed("a");
        assertEquals(GRANT_AND_ACKNOWLEDGE, purchases.receive(product, PURCHASED, "a", false));
        assertEquals(GRANT_ONLY, purchases.receive(product, PURCHASED, "a", true));
        assertEquals(GRANT_AND_ACKNOWLEDGE, purchases.receive(product, PURCHASED, "b", false));
    }

    @Test public void checksPlayStateBeforeRetryingAnAmbiguousFailure() {
        purchases.receive(product, PURCHASED, "a", false);
        purchases.acknowledgementFailed("a");
        assertEquals(GRANT_ONLY, purchases.receive(product, PURCHASED, "a", true));
    }

    @Test public void limitsAutomaticRetries() {
        assertEquals(2000, AdRemovalPurchases.retryDelayMillis(BillingResponseCode.NETWORK_ERROR, 0));
        assertEquals(4000, AdRemovalPurchases.retryDelayMillis(BillingResponseCode.SERVICE_DISCONNECTED, 1));
        assertEquals(8000, AdRemovalPurchases.retryDelayMillis(BillingResponseCode.ITEM_NOT_OWNED, 2));
        assertEquals(0, AdRemovalPurchases.retryDelayMillis(BillingResponseCode.NETWORK_ERROR, 3));
        assertEquals(0, AdRemovalPurchases.retryDelayMillis(BillingResponseCode.DEVELOPER_ERROR, 0));
    }
}
