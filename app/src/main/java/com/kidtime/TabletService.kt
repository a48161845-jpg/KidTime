package com.kidtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Kid(val id: String, var name: String, var dailyMin: Int, var leftSec: Int)

/**
 * Работает на ПЛАНШЕТЕ: считает время активного ребёнка, показывает экран блокировки,
 * раз в 3 секунды забирает команды с телефона и публикует своё состояние.
 */
class TabletService : Service() {
    private val lock = Any()
    private val kids = mutableListOf<Kid>()
    private var active = ""
    private var parentUntil = 0L
    private var day = ""
    private val log = mutableListOf<String>()

    @Volatile
    private var running = false
    private val main = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var msgView: TextView? = null
    private lateinit var wm: WindowManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        load()
        running = true
        Thread { tickLoop() }.start()
        Thread { syncLoop() }.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        main.post { hideOverlay() }
        super.onDestroy()
    }

    private fun startFg() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("kt", "KidTime", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, "kt")
            .setContentTitle("KidTime работает")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .build()
        startForeground(1, n)
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun addLog(s: String) {
        synchronized(lock) {
            log.add(SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date()) + " " + s)
            while (log.size > 50) log.removeAt(0)
        }
    }

    private fun load() {
        val s = Prefs.get(this, "state")
        if (s.isNotEmpty()) {
            try {
                val o = JSONObject(s)
                day = o.optString("day")
                active = o.optString("active")
                parentUntil = o.optLong("parentUntil")
                val ka = o.getJSONArray("kids")
                for (i in 0 until ka.length()) {
                    val k = ka.getJSONObject(i)
                    kids.add(Kid(k.getString("id"), k.getString("name"), k.getInt("daily"), k.getInt("left")))
                }
                val la = o.optJSONArray("log")
                if (la != null) for (i in 0 until la.length()) log.add(la.getString(i))
            } catch (e: Exception) {
                kids.clear()
            }
        }
        if (kids.isEmpty()) {
            kids.add(Kid("k1", "Брат", 300, 300 * 60))
            kids.add(Kid("k2", "Сестра", 180, 180 * 60))
        }
        if (day.isEmpty()) day = today()
    }

    private fun toJson(): JSONObject {
        synchronized(lock) {
            val o = JSONObject()
            o.put("day", day)
            o.put("active", active)
            o.put("parentUntil", parentUntil)
            o.put("now", System.currentTimeMillis())
            val ka = JSONArray()
            for (k in kids) {
                ka.put(
                    JSONObject().put("id", k.id).put("name", k.name)
                        .put("daily", k.dailyMin).put("left", k.leftSec)
                )
            }
            o.put("kids", ka)
            val la = JSONArray()
            for (l in log.takeLast(30)) la.put(l)
            o.put("log", la)
            return o
        }
    }

    private fun save() {
        Prefs.put(this, "state", toJson().toString())
    }

    private fun isScreenOn(): Boolean =
        (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive

    // ---------- счёт времени и блокировка ----------

    private fun tickLoop() {
        var last = System.currentTimeMillis()
        var n = 0
        while (running) {
            try {
                val now = System.currentTimeMillis()
                val raw = (now - last) / 1000L
                val dt = minOf(5L, raw).toInt()
                last = if (raw > 5) now else last + dt * 1000L

                var msg: String? = null
                synchronized(lock) {
                    val t = today()
                    if (day != t) {
                        day = t
                        for (k in kids) k.leftSec = k.dailyMin * 60
                        addLog("Новый день: время обновлено")
                        save()
                    }
                    if (now >= parentUntil) {
                        val k = kids.find { it.id == active }
                        if (k == null) {
                            msg = "Планшет заблокирован"
                        } else if (k.leftSec <= 0) {
                            msg = k.name + ": время на сегодня вышло"
                        } else if (dt > 0 && isScreenOn()) {
                            k.leftSec = maxOf(0, k.leftSec - dt)
                        }
                    }
                }
                val m = msg
                main.post { if (m == null) hideOverlay() else showOverlay(m) }
                n++
                if (n % 10 == 0) save()
            } catch (e: Exception) {
            }
            try {
                Thread.sleep(1000)
            } catch (e: InterruptedException) {
            }
        }
    }

    private fun showOverlay(msg: String) {
        if (!Settings.canDrawOverlays(this)) return
        val mv = msgView
        if (overlay != null && mv != null) {
            mv.text = msg
            return
        }
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setBackgroundColor(Color.parseColor("#101820"))
        root.setPadding(60, 60, 60, 60)

        val tv = TextView(this)
        tv.text = msg
        tv.textSize = 30f
        tv.setTextColor(Color.WHITE)
        tv.gravity = Gravity.CENTER
        root.addView(tv)

        val et = EditText(this)
        et.hint = "Пароль родителя"
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        et.setTextColor(Color.WHITE)
        et.setHintTextColor(Color.GRAY)
        root.addView(et, LinearLayout.LayoutParams(600, LinearLayout.LayoutParams.WRAP_CONTENT))

        val b = Button(this)
        b.text = "Открыть"
        b.setOnClickListener {
            val typed = et.text.toString()
            if (typed.isNotEmpty() && typed == Prefs.get(this, "pass")) {
                synchronized(lock) {
                    parentUntil = System.currentTimeMillis() + 10 * 60000L
                    addLog("Родитель открыл по паролю (10 мин)")
                    save()
                }
                et.setText("")
                hideOverlay()
            } else {
                et.setText("")
                et.hint = "Неверный пароль"
            }
        }
        root.addView(b)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        )
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        try {
            wm.addView(root, lp)
            overlay = root
            msgView = tv
        } catch (e: Exception) {
        }
    }

    private fun hideOverlay() {
        overlay?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
            }
        }
        overlay = null
        msgView = null
    }

    // ---------- связь с телефоном ----------

    private fun syncLoop() {
        while (running) {
            try {
                val cmds = Net.getCmds(this)
                if (cmds != null) {
                    val keys = cmds.keys().asSequence().toList().sorted()
                    for (key in keys) {
                        val c = cmds.optJSONObject(key)
                        if (c != null) applyCmd(c)
                        Net.delCmd(this, key)
                    }
                }
                Net.putState(this, toJson())
            } catch (e: Exception) {
            }
            try {
                Thread.sleep(3000)
            } catch (e: InterruptedException) {
            }
        }
    }

    private fun applyCmd(c: JSONObject) {
        synchronized(lock) {
            val kid = kids.find { it.id == c.optString("kid") }
            when (c.optString("t")) {
                "active" -> {
                    if (kid != null) {
                        active = kid.id
                        parentUntil = 0L
                        addLog("Сейчас сидит: " + kid.name)
                    }
                }
                "adjust" -> {
                    if (kid != null) {
                        val d = c.optInt("min")
                        kid.leftSec = maxOf(0, kid.leftSec + d * 60)
                        val sign = if (d > 0) "+" else ""
                        addLog(kid.name + ": " + sign + d + " мин. " + c.optString("why"))
                    }
                }
                "parent" -> {
                    val m = c.optInt("min", 10)
                    parentUntil = System.currentTimeMillis() + m * 60000L
                    addLog("Родитель открыл планшет на $m мин")
                }
                "lock" -> {
                    parentUntil = 0L
                    active = ""
                    addLog("Планшет заблокирован")
                }
                "daily" -> {
                    if (kid != null) {
                        val m = c.optInt("min", kid.dailyMin)
                        val diff = (m - kid.dailyMin) * 60
                        kid.dailyMin = m
                        kid.leftSec = maxOf(0, kid.leftSec + diff)
                        addLog(kid.name + ": лимит в день теперь " + m + " мин")
                    }
                }
                "rename" -> {
                    if (kid != null) {
                        val nn = c.optString("name")
                        if (nn.isNotBlank()) {
                            addLog(kid.name + " переименован в " + nn)
                            kid.name = nn
                        }
                    }
                }
            }
            save()
        }
    }
}
