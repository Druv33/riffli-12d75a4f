package app.riffli;

import android.app.Activity;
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
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@CapacitorPlugin(name = "PlayBilling")
public class PlayBillingPlugin extends Plugin implements PurchasesUpdatedListener {
    private BillingClient billingClient;
    private final Map<String, ProductDetails> productCache = new HashMap<>();
    private PluginCall pendingPurchaseCall = null;

    @Override
    public void load() {
        super.load();
        ensureClient();
    }

    @Override
    protected void handleOnDestroy() {
        if (billingClient != null) {
            try {
                billingClient.endConnection();
            } catch (Exception ignored) {}
            billingClient = null;
        }
        pendingPurchaseCall = null;
        super.handleOnDestroy();
    }

    private void ensureClient() {
        if (billingClient != null) return;
        PendingPurchasesParams pendingParams = PendingPurchasesParams.newBuilder()
            .enableOneTimeProducts()
            .build();
        billingClient = BillingClient.newBuilder(getContext())
            .setListener(this)
            .enablePendingPurchases(pendingParams)
            .enableAutoServiceReconnection()
            .build();
    }

    private void withConnection(Runnable onReady, PluginCall failCall) {
        ensureClient();
        if (billingClient.isReady()) {
            onReady.run();
            return;
        }
        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult billingResult) {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    onReady.run();
                } else if (failCall != null) {
                    failCall.reject("Google Play Billing unavailable (" + billingResult.getResponseCode() + "): " + billingResult.getDebugMessage());
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                // Auto-reconnection is enabled; next call will reconnect cleanly.
            }
        });
    }

    @Nullable
    private ProductDetails.OneTimePurchaseOfferDetails resolveOneTimeOffer(ProductDetails pd) {
        if (pd == null) return null;
        ProductDetails.OneTimePurchaseOfferDetails single = pd.getOneTimePurchaseOfferDetails();
        if (single != null) return single;
        List<ProductDetails.OneTimePurchaseOfferDetails> list = pd.getOneTimePurchaseOfferDetailsList();
        if (list != null && !list.isEmpty()) return list.get(0);
        return null;
    }

    private JSObject serializeProduct(ProductDetails pd) {
        JSObject obj = new JSObject();
        obj.put("productId", pd.getProductId());
        obj.put("title", pd.getTitle());
        obj.put("name", pd.getName());
        obj.put("description", pd.getDescription());
        ProductDetails.OneTimePurchaseOfferDetails offer = resolveOneTimeOffer(pd);
        if (offer != null) {
            obj.put("formattedPrice", offer.getFormattedPrice());
            obj.put("currencyCode", offer.getPriceCurrencyCode());
            obj.put("priceAmountMicros", offer.getPriceAmountMicros());
        }
        return obj;
    }

    private JSObject serializePurchase(Purchase p) {
        JSObject obj = new JSObject();
        List<String> products = p.getProducts();
        obj.put("productId", products != null && !products.isEmpty() ? products.get(0) : "");
        obj.put("purchaseToken", p.getPurchaseToken());
        obj.put("orderId", p.getOrderId() != null ? p.getOrderId() : "");
        obj.put("packageName", p.getPackageName());
        obj.put("purchaseTime", p.getPurchaseTime());
        obj.put("purchaseState", p.getPurchaseState());
        obj.put("acknowledged", p.isAcknowledged());
        return obj;
    }

    private static final java.util.List<String> CATALOG = java.util.Arrays.asList(
        "riffli_mini_60", "riffli_starter_150", "riffli_pro_500", "riffli_power_1000");
    @PluginMethod
    public void getProducts(PluginCall call) {
        JSArray idsArr = call.getArray("productIds");
        List<QueryProductDetailsParams.Product> productList = new ArrayList<>();
        if (idsArr != null) {
            try {
                List<String> ids = idsArr.toList();
                for (String id : ids) {
                    if (id != null && CATALOG.contains(id.trim())) {
                        productList.add(QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(id.trim())
                            .setProductType(BillingClient.ProductType.INAPP)
                            .build());
                    }
                }
            } catch (Exception e) {
                call.reject("Invalid productIds");
                return;
            }
        }
        if (productList.isEmpty()) {
            JSObject empty = new JSObject();
            empty.put("products", new JSArray());
            call.resolve(empty);
            return;
        }

        withConnection(() -> {
            QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(productList)
                .build();
            billingClient.queryProductDetailsAsync(params, (billingResult, queryProductDetailsResult) -> {
                if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                    call.reject("Could not load Play Store products: " + billingResult.getDebugMessage());
                    return;
                }
                List<ProductDetails> detailsList = queryProductDetailsResult != null && queryProductDetailsResult.getProductDetailsList() != null
                    ? queryProductDetailsResult.getProductDetailsList()
                    : Collections.emptyList();
                JSArray out = new JSArray();
                for (ProductDetails pd : detailsList) {
                    productCache.put(pd.getProductId(), pd);
                    out.put(serializeProduct(pd));
                }
                JSObject res = new JSObject();
                res.put("products", out);
                call.resolve(res);
            });
        }, call);
    }

    @PluginMethod
    public void purchase(PluginCall call) {
        String productId = call.getString("productId", "").trim();
        String obfuscatedAccountId = call.getString("obfuscatedAccountId", "").trim();
        if (!CATALOG.contains(productId) || obfuscatedAccountId.isEmpty()) {
            call.reject("Missing productId");
            return;
        }
        Activity activity = getActivity();
        if (activity == null) {
            call.reject("Activity unavailable");
            return;
        }
        if (pendingPurchaseCall != null) {
            call.reject("Another purchase is already in progress");
            return;
        }

        withConnection(() -> {
            ProductDetails cached = productCache.get(productId);
            if (cached != null) {
                launchFlow(activity, cached, obfuscatedAccountId, call);
                return;
            }
            QueryProductDetailsParams.Product p = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build();
            QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(Collections.singletonList(p))
                .build();
            billingClient.queryProductDetailsAsync(params, (billingResult, queryProductDetailsResult) -> {
                if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                    call.reject("Product lookup failed: " + billingResult.getDebugMessage());
                    return;
                }
                List<ProductDetails> list = queryProductDetailsResult != null && queryProductDetailsResult.getProductDetailsList() != null
                    ? queryProductDetailsResult.getProductDetailsList()
                    : Collections.emptyList();
                if (list.isEmpty()) {
                    call.reject("Product not available in Google Play yet. Make sure you installed via Play Internal Testing.");
                    return;
                }
                ProductDetails pd = list.get(0);
                productCache.put(pd.getProductId(), pd);
                launchFlow(activity, pd, obfuscatedAccountId, call);
            });
        }, call);
    }

    private void launchFlow(Activity activity, ProductDetails pd, String obfuscatedAccountId, PluginCall call) {
        BillingFlowParams.ProductDetailsParams.Builder pdBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(pd);
        ProductDetails.OneTimePurchaseOfferDetails offer = resolveOneTimeOffer(pd);
        if (offer != null && offer.getOfferToken() != null && !offer.getOfferToken().isEmpty()) {
            pdBuilder.setOfferToken(offer.getOfferToken());
        }

        BillingFlowParams.Builder flowBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(Collections.singletonList(pdBuilder.build()));
        if (!obfuscatedAccountId.isEmpty()) {
            flowBuilder.setObfuscatedAccountId(obfuscatedAccountId);
        }

        pendingPurchaseCall = call;
        activity.runOnUiThread(() -> {
            BillingResult launchResult = billingClient.launchBillingFlow(activity, flowBuilder.build());
            if (launchResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                PluginCall c = pendingPurchaseCall;
                pendingPurchaseCall = null;
                if (c != null) {
                    c.reject("Could not open Google Play checkout: " + launchResult.getDebugMessage());
                }
            }
        });
    }

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult billingResult, @Nullable List<Purchase> purchases) {
        PluginCall call = pendingPurchaseCall;
        pendingPurchaseCall = null;
        if (call == null) return;

        int code = billingResult.getResponseCode();
        if (code == BillingClient.BillingResponseCode.OK && purchases != null && !purchases.isEmpty()) {
            Purchase p = purchases.get(0);
            if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) {
                call.reject("PURCHASE_PENDING");
                return;
            }
            call.resolve(serializePurchase(p));
        } else if (code == BillingClient.BillingResponseCode.USER_CANCELED) {
            call.reject("USER_CANCELED");
        } else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            call.reject("ITEM_ALREADY_OWNED");
        } else {
            call.reject("Google Play purchase failed (" + code + "): " + billingResult.getDebugMessage());
        }
    }

    @PluginMethod
    public void consumePurchase(PluginCall call) {
        String token = call.getString("purchaseToken", "").trim();
        if (token.isEmpty()) {
            call.reject("Missing purchaseToken");
            return;
        }
        withConnection(() -> {
            ConsumeParams params = ConsumeParams.newBuilder()
                .setPurchaseToken(token)
                .build();
            billingClient.consumeAsync(params, (billingResult, purchaseToken) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    JSObject res = new JSObject();
                    res.put("ok", true);
                    res.put("purchaseToken", purchaseToken);
                    call.resolve(res);
                } else {
                    call.reject("Consume failed: " + billingResult.getDebugMessage());
                }
            });
        }, call);
    }

    @PluginMethod
    public void getPendingPurchases(PluginCall call) {
        withConnection(() -> {
            QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build();
            billingClient.queryPurchasesAsync(params, (billingResult, purchasesList) -> {
                if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                    call.reject("Could not query purchases: " + billingResult.getDebugMessage());
                    return;
                }
                JSArray arr = new JSArray();
                if (purchasesList != null) {
                    for (Purchase p : purchasesList) {
                        if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                            arr.put(serializePurchase(p));
                        }
                    }
                }
                JSObject res = new JSObject();
                res.put("purchases", arr);
                call.resolve(res);
            });
        }, call);
    }
}
