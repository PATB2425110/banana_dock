package com.car.dockbar.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import com.car.dockbar.util.Logx
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 适配 OneOS / Flyme Auto 版 QQ 音乐（`com.flyme.auto.music`）。
 *
 * 该版本的前台服务通知为空（仅保活），且车机端 `MediaButtonListenerForTv` 的
 * `notifyMetaChangeToSystem` 为空实现，不会往标准 `MediaSession` 写歌名与封面；
 * 歌曲信息、播放状态与专辑图通过其导出的 `OpenManagerService`（`IMusicManager`）分发。
 */
object FlymeMusicClient {

    const val PKG = "com.flyme.auto.music"
    private const val CLS = "com.flyme.auto.music.bussinesscenter.service.OpenManagerService"
    private const val MANAGER_DESC = "com.flyme.auto.music.opensdk.IMusicManager"
    private const val DATA_CB_DESC = "com.flyme.auto.music.opensdk.callback.IMusicDataCallBack"
    private const val CALL_CB_DESC = "com.flyme.auto.music.opensdk.callback.IMusicCallback"

    private const val TX_REGIST_CALLBACK = 2
    private const val TX_UNREGIST_CALLBACK = 3
    private const val TX_CALL = 4

    private const val ACTION_SONG_INFO = "UPDATE_CURRENT_SONG_INFO"
    private const val ACTION_SONG_STATE = "UPDATE_CURRENT_SONG_STATE"

    private val main = Handler(Looper.getMainLooper())
    private val artExecutor = Executors.newSingleThreadExecutor()

    private var appCtx: Context? = null
    private var bound = false
    private var manager: IBinder? = null
    private var rebindScheduled = false

    @Volatile
    private var currentTitle = ""
    @Volatile
    private var currentArtist = ""
    @Volatile
    private var currentAlbum = ""
    @Volatile
    private var currentArtUrl = ""
    @Volatile
    private var currentArt: Bitmap? = null
    @Volatile
    private var currentPlaying = false

    private var cachedArtUrl = ""
    private var cachedArt: Bitmap? = null

    private val deathRecipient = IBinder.DeathRecipient {
        Logx.w("QQ音乐：OpenManagerService 连接断开")
        main.post {
            manager = null
            bound = false
            scheduleRebind(3000L)
        }
    }

    private val dataCallback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(DATA_CB_DESC)
                return true
            }
            return try {
                data.enforceInterface(DATA_CB_DESC)
                when (code) {
                    1 -> {
                        val action = data.readString().orEmpty()
                        val json = data.readString().orEmpty()
                        reply?.writeNoException()
                        handlePushEvent(action, json)
                    }
                    2 -> {
                        data.readString()
                        reply?.writeNoException()
                        reply?.writeInt(1)
                        Bundle().writeToParcel(reply!!, 0)
                    }
                    else -> reply?.writeNoException()
                }
                true
            } catch (t: Throwable) {
                Logx.e("QQ音乐：回调解析失败", t)
                true
            }
        }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            service ?: return
            manager = service
            runCatching { service.linkToDeath(deathRecipient, 0) }
            Logx.d("QQ音乐：已连接 OpenManagerService")
            val pkg = appCtx?.packageName ?: "com.car.dockbar"
            registerCallback(service, pkg)
            queryInitialState(service, pkg)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            manager = null
            bound = false
            Logx.w("QQ音乐：OpenManagerService 断开")
            scheduleRebind(3000L)
        }

        override fun onBindingDied(name: ComponentName?) {
            onServiceDisconnected(name)
        }
    }

    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        if (manager != null || bound) return
        bindIfInstalled(appCtx!!)
    }

    fun ensureConnected(ctx: Context) {
        appCtx = ctx.applicationContext
        if (manager == null && !bound) {
            bindIfInstalled(appCtx!!)
        }
    }

    fun stop(ctx: Context) {
        val m = manager
        if (m != null) {
            runCatching { unregisterCallback(m, ctx.packageName) }
            runCatching { m.unlinkToDeath(deathRecipient, 0) }
        }
        manager = null
        if (bound) {
            runCatching { ctx.applicationContext.unbindService(conn) }
            bound = false
        }
        rebindScheduled = false
    }

    fun playPause(isCurrentlyPlaying: Boolean) {
        val m = manager ?: return
        val pkg = appCtx?.packageName ?: "com.car.dockbar"
        val method = if (isCurrentlyPlaying) "onPause" else "onPlay"
        callAsync(m, pkg, method, "") { resp ->
            Logx.d("QQ音乐：$method → $resp")
        }
    }

    fun next() {
        val m = manager ?: return
        val pkg = appCtx?.packageName ?: "com.car.dockbar"
        callAsync(m, pkg, "onNext", "") { resp ->
            Logx.d("QQ音乐：onNext → $resp")
        }
    }

    fun previous() {
        val m = manager ?: return
        val pkg = appCtx?.packageName ?: "com.car.dockbar"
        callAsync(m, pkg, "onPrev", "") { resp ->
            Logx.d("QQ音乐：onPrev → $resp")
        }
    }

    private fun isInstalled(ctx: Context): Boolean = runCatching {
        ctx.packageManager.getPackageInfo(PKG, 0)
        true
    }.getOrDefault(false)

    private fun bindIfInstalled(ctx: Context) {
        if (!isInstalled(ctx)) return
        val intent = Intent().setClassName(PKG, CLS)
        val ok = runCatching { ctx.bindService(intent, conn, Context.BIND_AUTO_CREATE) }
            .getOrElse {
                Logx.e("QQ音乐：绑定 OpenManagerService 异常: ${it.message}")
                false
            }
        bound = ok
        Logx.d("QQ音乐：bind $PKG → $ok")
        if (!ok) {
            scheduleRebind(5000L)
        }
    }

    private fun scheduleRebind(delayMs: Long) {
        if (rebindScheduled) return
        val ctx = appCtx ?: return
        if (!isInstalled(ctx)) return
        rebindScheduled = true
        main.postDelayed({
            rebindScheduled = false
            if (manager == null && !bound) {
                bindIfInstalled(ctx)
            }
        }, delayMs)
    }

    private fun registerCallback(m: IBinder, pkg: String) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(MANAGER_DESC)
            data.writeString(pkg)
            data.writeStrongBinder(dataCallback)
            m.transact(TX_REGIST_CALLBACK, data, reply, 0)
            reply.readException()
        } catch (t: Throwable) {
            Logx.e("QQ音乐：registCallBack 失败", t)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun unregisterCallback(m: IBinder, pkg: String) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(MANAGER_DESC)
            data.writeString(pkg)
            data.writeStrongBinder(dataCallback)
            m.transact(TX_UNREGIST_CALLBACK, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun queryInitialState(m: IBinder, pkg: String) {
        callAsync(m, pkg, "getCurrentMedia", "") { resp ->
            val obj = runCatching { JSONObject(resp) }.getOrNull() ?: return@callAsync
            if (obj.optInt("code", -1) != 0) return@callAsync
            val data = obj.optJSONObject("data") ?: return@callAsync
            applySongJson(data)
        }
        callAsync(m, pkg, "getCurrentPlayState", "") { resp ->
            val obj = runCatching { JSONObject(resp) }.getOrNull() ?: return@callAsync
            if (obj.optInt("code", -1) != 0) return@callAsync
            val data = obj.optJSONObject("data") ?: return@callAsync
            if (data.has("state")) {
                applyPlayState(data.optInt("state", 0))
            }
        }
    }

    private fun callAsync(
        m: IBinder,
        pkg: String,
        method: String,
        params: String,
        onResult: (String) -> Unit
    ) {
        val cb = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code == INTERFACE_TRANSACTION) {
                    reply?.writeString(CALL_CB_DESC)
                    return true
                }
                return try {
                    data.enforceInterface(CALL_CB_DESC)
                    if (code == 1) {
                        val json = data.readString().orEmpty()
                        reply?.writeNoException()
                        onResult(json)
                    } else {
                        reply?.writeNoException()
                    }
                    true
                } catch (t: Throwable) {
                    Logx.e("QQ音乐：call($method) 回调异常", t)
                    true
                }
            }
        }
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(MANAGER_DESC)
            data.writeString(pkg)
            data.writeString(method)
            data.writeString(params)
            data.writeStrongBinder(cb)
            m.transact(TX_CALL, data, reply, 0)
            reply.readException()
        } catch (t: Throwable) {
            Logx.e("QQ音乐：call($method) 失败", t)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun handlePushEvent(action: String, json: String) {
        when (action) {
            ACTION_SONG_INFO -> {
                val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
                applySongJson(obj)
            }
            ACTION_SONG_STATE -> {
                val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
                if (obj.has("state")) {
                    applyPlayState(obj.optInt("state", 0))
                }
            }
        }
    }

    private fun applySongJson(obj: JSONObject) {
        val title = obj.optString("songName", "").trim()
        if (title.isEmpty()) return
        val artist = obj.optString("singerName", "").trim()
        val album = obj.optString("albumName", "").trim()
        val picUrl = obj.optString("albumPic", "").trim()

        val urlChanged = picUrl != currentArtUrl
        currentTitle = title
        currentArtist = artist
        currentAlbum = album
        currentArtUrl = picUrl

        if (picUrl.isEmpty()) {
            currentArt = null
        } else if (picUrl == cachedArtUrl && cachedArt != null) {
            currentArt = cachedArt
        } else if (urlChanged) {
            currentArt = null
            fetchArtAsync(picUrl)
        }

        Logx.d("QQ音乐：曲目更新 title=$title artist=$artist album=$album hasPicUrl=${picUrl.isNotEmpty()}")
        notifyBridge()
    }

    private fun applyPlayState(state: Int) {
        // 4=STARTED/PLAYING, 101=BUFFERING, 2=PREPARED; 501=PAUSED, 601/7/1001/1002/0=STOPPED
        val playing = state == 4 || state == 101 || state == 2
        if (playing == currentPlaying && currentTitle.isEmpty()) return
        currentPlaying = playing
        Logx.d("QQ音乐：播放状态 state=$state playing=$playing")
        notifyBridge()
    }

    private fun fetchArtAsync(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        artExecutor.execute {
            val bmp = downloadBitmap(url) ?: return@execute
            main.post {
                cachedArtUrl = url
                cachedArt = bmp
                if (currentArtUrl == url) {
                    currentArt = bmp
                    notifyBridge()
                }
            }
        }
    }

    private fun downloadBitmap(urlStr: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                instanceFollowRedirects = true
                doInput = true
            }
            conn.connect()
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { stream ->
                val decoded = BitmapFactory.decodeStream(stream) ?: return null
                decoded.copy(Bitmap.Config.ARGB_8888, false)
            }
        } catch (t: Throwable) {
            Logx.w("QQ音乐：下载专辑图失败 $urlStr: ${t.message}")
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun notifyBridge() {
        MediaBridge.onFlymeTrack(
            title = currentTitle,
            artist = currentArtist,
            album = currentAlbum,
            art = currentArt,
            playing = currentPlaying
        )
    }
}
