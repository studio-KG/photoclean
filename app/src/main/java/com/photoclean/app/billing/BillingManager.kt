package com.photoclean.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Google Play Billing — "1회성 인앱 결제" 스켈레톤.
 *
 *  - 상품 ID : photoclean_pro_once
 *  - 가격    : ₩9,900 (Play Console 에서 설정) · 1회 결제 · 구독 없음
 *  - 무료 범위 : 스캔 · 미리보기 · 스와이프 · 휴지통 보내기 전부 무료
 *  - 유료 범위 : 정리 리포트 PDF 내보내기, 대용량 일괄 선택 모드(수동 체크), 이후 추가 도구
 *
 * 주의: Play Billing 은 Google Play 로 설치(내부/비공개 테스트 트랙 포함)된 앱에서만 동작한다.
 *       사이드로드한 debug APK 에서는 "상품 정보를 불러오지 못했어요" 메시지만 나온다.
 */
class BillingManager(context: Context) {

    companion object {
        const val PRO_PRODUCT_ID = "photoclean_pro_once"
        const val PRO_PRICE_LABEL = "9,900원"
    }

    private val appContext = context.applicationContext

    private val _isPro = MutableStateFlow(false)
    val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var billingClient: BillingClient? = null
    private var productDetails: ProductDetails? = null
    private var connected = false
    private var pendingPurchaseActivity: WeakReference<Activity>? = null

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { handlePurchase(it) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _message.value = "결제를 취소했어요. 아무것도 청구되지 않았어요."
            }
            else -> {
                _message.value = "결제를 완료하지 못했어요 (오류 ${billingResult.responseCode}). " +
                    "Play 스토어에서 설치한 버전에서 다시 시도해 주세요."
            }
        }
    }

    fun start() {
        if (billingClient != null) return
        val client = BillingClient.newBuilder(appContext)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            )
            .build()
        billingClient = client
        connect(client)
    }

    private fun connect(client: BillingClient) {
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                connected = billingResult.responseCode == BillingClient.BillingResponseCode.OK
                if (connected) {
                    queryProductDetails()
                    refreshPurchases()
                    maybeLaunchPending()
                } else {
                    pendingPurchaseActivity = null
                }
            }

            override fun onBillingServiceDisconnected() {
                connected = false
            }
        })
    }

    private fun queryProductDetails() {
        val client = billingClient ?: return
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRO_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()
        client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                productDetails = productDetailsList.firstOrNull { it.productId == PRO_PRODUCT_ID }
                maybeLaunchPending()
            }
        }
    }

    private fun maybeLaunchPending() {
        val activity = pendingPurchaseActivity?.get() ?: return
        if (!connected || productDetails == null) return
        pendingPurchaseActivity = null
        launchBillingFlowInternal(activity)
    }

    /** 구매 내역으로 Pro 상태를 복원한다 (앱 재설치·기기 변경 시에도 복원). */
    fun refreshPurchases() {
        val client = billingClient ?: return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                var found = false
                for (purchase in purchases) {
                    if (purchase.products.contains(PRO_PRODUCT_ID) &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    ) {
                        found = true
                        handlePurchase(purchase)
                    }
                }
                if (found) _isPro.value = true
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (!purchase.products.contains(PRO_PRODUCT_ID)) return
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        _isPro.value = true
        if (!purchase.isAcknowledged) {
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient?.acknowledgePurchase(params) { _ ->
                // 소비형이 아닌 1회성 상품: 환불 방지를 위해 acknowledge 한다.
            }
        }
    }

    /** Play 결제 화면을 연다. Activity 가 필요하다. */
    fun launchPurchase(activity: Activity) {
        val client = billingClient
        if (client == null) {
            _message.value = "Google Play 결제를 준비하고 있어요. 잠시 후 다시 시도해 주세요."
            return
        }
        if (!connected) {
            pendingPurchaseActivity = WeakReference(activity)
            _message.value = "Google Play 에 연결한 뒤 결제 화면을 열게요. 잠시만 기다려 주세요."
            connect(client)
            return
        }
        val details = productDetails
        if (details == null) {
            pendingPurchaseActivity = WeakReference(activity)
            queryProductDetails()
            _message.value = "상품 정보를 불러오는 중이에요. 잠시 후 다시 시도해 주세요."
            return
        }
        launchBillingFlowInternal(activity)
    }

    private fun launchBillingFlowInternal(activity: Activity) {
        val client = billingClient ?: return
        val details = productDetails ?: return
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()
        val result = client.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _message.value = "결제 화면을 열지 못했어요 (오류 ${result.responseCode})."
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun close() {
        billingClient?.endConnection()
        billingClient = null
        connected = false
        pendingPurchaseActivity = null
    }
}
