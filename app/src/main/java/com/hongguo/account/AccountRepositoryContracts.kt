package com.hongguo.account

import com.hongguo.account.protocol.AccountCredentials
import com.hongguo.account.protocol.AppPhoneLogin
import com.hongguo.account.protocol.CloudAccountClient
import com.hongguo.account.protocol.CloudProgress
import com.hongguo.account.protocol.CloudReservation
import com.hongguo.account.protocol.GuessCursor
import com.hongguo.account.protocol.GuessFeedClient
import com.hongguo.account.protocol.GuessImpression
import com.hongguo.account.protocol.PhoneLogin
import com.hongguo.account.protocol.RelatedWork
import com.hongguo.account.protocol.ReservationOrigin
import com.hongguo.account.protocol.WebLogin
import com.hongguo.account.protocol.WebsiteProfile
import com.myhongguo.android.baseHttpClient
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

// 从全应用共享底座派生：旧写法每次都 newBuilder 一条全新连接池与调度线程，
// 账号请求和媒体请求各自握手、各自占线程，换不来任何隔离收益。
internal fun accountHttp() = baseHttpClient.newBuilder().callTimeout(25, TimeUnit.SECONDS)
    .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build()

internal class LiveAccountGateway(http: OkHttpClient) : AccountGateway {
    private val client = CloudAccountClient(http)
    override fun prepareCredentials(credentials: AccountCredentials) = client.prepareCredentials(credentials)
    override fun profile(credentials: AccountCredentials, onWebsite: (WebsiteProfile) -> Unit) = client.profile(credentials, onWebsite)
    override fun history(credentials: AccountCredentials) = client.history(credentials)
    override fun favorites(credentials: AccountCredentials) = client.favorites(credentials)
    override fun favoriteShelf(credentials: AccountCredentials) = client.favoriteShelf(credentials)
    override fun reservations(credentials: AccountCredentials, online: Boolean) = client.reservations(credentials, online)
    override fun reservationsForConfirmation(credentials: AccountCredentials, online: Boolean) =
        client.reservations(credentials, online, requireComplete = true)
    override fun readHistory(credentials: AccountCredentials) = client.readHistory(credentials)
    override fun likes(credentials: AccountCredentials) = client.likes(credentials)
    override fun stats(credentials: AccountCredentials) = client.stats(credentials)
    override fun setFavorite(credentials: AccountCredentials, id: String, add: Boolean) = client.setFavorite(credentials, id, add)
    override fun reserve(credentials: AccountCredentials, work: RelatedWork) = client.reserve(credentials, work)
    override fun cancelReservation(credentials: AccountCredentials, reservation: CloudReservation, origin: ReservationOrigin) =
        client.cancelReservation(credentials, reservation, origin)
    override fun upload(credentials: AccountCredentials, progress: CloudProgress, episodeCount: Int) =
        client.upload(credentials, progress, episodeCount)
    private val guess = GuessFeedClient(http)
    override fun recommendations(credentials: AccountCredentials?, cursor: GuessCursor) = guess.page(credentials, cursor)
    override fun reportRecommendationImpressions(credentials: AccountCredentials?, impressions: List<GuessImpression>) {
        guess.reportImpressions(credentials, impressions)
    }
    override fun cancelAll() { client.cancelAll(); guess.cancelAll() }
}

internal class LiveAccountLogin(private val http: OkHttpClient, private val smsDevice: SmsDeviceRegistration) : AccountLogin {
    internal val login = WebLogin(http)

    @Volatile private var cancelled = false

    @Volatile private var phone: AppPhoneLogin? = null
    override fun qr() = login.qr()
    override fun poll() = login.poll()
    override fun credentials() = login.credentials()
    override fun send(number: String): PhoneLogin.Sent {
        if (cancelled) throw CancellationException()
        val attempt = AppPhoneLogin(http, smsDevice.obtain())
        phone = attempt
        if (cancelled) {
            attempt.cancel()
            throw CancellationException()
        }
        return attempt.send(number)
    }
    override fun verify(code: String) = checkNotNull(phone).verify(code)
    override fun cancel() {
        cancelled = true
        login.cancel()
        phone?.cancel()
    }
}

internal fun liveAccountLoginFactory(http: OkHttpClient, store: AccountStore): () -> AccountLogin {
    val registration = store.smsDeviceRegistration(CloudAccountClient(http)::registerDevice)
    return { LiveAccountLogin(http, registration) }
}
