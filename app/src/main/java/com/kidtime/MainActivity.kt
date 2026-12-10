package com.kidtime

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private val ui = Handler(Looper.getMainLooper())
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private var unlockedUntil = 0L
    private var polling = false
    private var gen = 0
    private var sig = ""
    private val timeViews = HashMap<String, TextView>()
    private lateinit var statusV: TextView
    private lateinit var kidsBox: LinearLayout
    private lateinit var logV: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.get(this, "mode") == "phone") startPolling()
    }

    override fun onPause() {
        super.onPause()
        polling = false
    }

    // ---------- помощники ----------

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        if (bold) t.setTypeface(null, Typeface.BOLD)
        t.setPadding(0, dp(6), 0, dp(6))
        return t
    }

    private fun btn(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.setOnClickListener { onClick() }
        return b
    }

    private fun edit(hint: String, value: String = "", password: Boolean = false): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(value)
        if (password) e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        return e
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun render() {
        val sv = ScrollView(this)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(24), dp(16), dp(16))
        sv.addView(root)
        setContentView(sv)
        when (Prefs.get(this, "mode")) {
            "tablet" -> tabletScreen()
            "phone" -> {
                phoneScreen()
                startPolling()
            }
            else -> setupScreen()
        }
    }

    // ---------- первый запуск ----------

    private fun setupScreen() {
        polling = false
        root.addView(tv("KidTime — настройка", 24f, true))
        root.addView(
            tv(
                "1) Адрес базы Firebase (одинаковый на планшете и телефоне).\n" +
                    "2) Код семьи — любой, от 10 символов, одинаковый на обоих устройствах."
            )
        )
        val db = edit("https://ВАШ-ПРОЕКТ-default-rtdb.firebaseio.com", Prefs.get(this, "db"))
        val savedCode = Prefs.get(this, "code")
        val code = edit(
            "Код семьи",
            if (savedCode.isEmpty()) UUID.randomUUID().toString().replace("-", "").take(14) else savedCode
        )
        root.addView(db)
        root.addView(code)
        root.addView(btn("Это ПЛАНШЕТ (у детей)") { choose("tablet", db, code) })
        root.addView(btn("Это ТЕЛЕФОН (у меня)") { choose("phone", db, code) })
    }

    private fun choose(mode: String, db: EditText, code: EditText) {
        val d = db.text.toString().trim()
        val c = code.text.toString().trim()
        if (!d.startsWith("https://") || c.length < 10) {
            toast("Нужен адрес https://… и код от 10 символов")
            return
        }
        Prefs.put(this, "db", d)
        Prefs.put(this, "code", c)
        Prefs.put(this, "mode", mode)
        render()
    }

    // ---------- экран ПЛАНШЕТА ----------

    private fun tabletScreen() {
        polling = false
        val pass = Prefs.get(this, "pass")
        if (pass.isNotEmpty() && System.currentTimeMillis() > unlockedUntil) {
            root.addView(tv("Введите пароль родителя", 22f, true))
            val p = edit("Пароль", "", true)
            root.addView(p)
            root.addView(btn("Войти") {
                if (p.text.toString() == pass) {
                    unlockedUntil = System.currentTimeMillis() + 3 * 60000L
                    render()
                } else {
                    toast("Неверный пароль")
                }
            })
            return
        }

        root.addView(tv("Планшет", 24f, true))
        root.addView(tv("Код семьи: " + Prefs.get(this, "code")))
        val ok = Settings.canDrawOverlays(this)
        root.addView(tv("Показ поверх окон: " + if (ok) "разрешён ✓" else "НЕ разрешён ✗ (нажмите кнопку 1)"))

        root.addView(btn("1. Разрешить показ поверх окон") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        root.addView(btn("2. Не ограничивать батарею") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                toast("Откройте настройки батареи вручную")
            }
        })
        root.addView(btn("3. Защита от удаления приложения") {
            val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(this, AdminReceiver::class.java))
            i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Чтобы приложение нельзя было просто удалить")
            startActivity(i)
        })

        root.addView(tv("4. Ваш пароль для разблокировки планшета", 16f, true))
        val p = edit("Пароль родителя (от 4 символов)", pass, true)
        root.addView(p)
        root.addView(btn("▶ Сохранить пароль и ЗАПУСТИТЬ") {
            val np = p.text.toString()
            if (np.length < 4) {
                toast("Пароль минимум 4 символа")
                return@btn
            }
            Prefs.put(this, "pass", np)
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
            if (!Settings.canDrawOverlays(this)) toast("Сначала разрешите показ поверх окон (кнопка 1)")
            startForegroundService(Intent(this, TabletService::class.java))
            toast("Служба запущена")
        })
        root.addView(btn("■ Остановить службу") {
            stopService(Intent(this, TabletService::class.java))
            toast("Служба остановлена")
        })
        root.addView(btn("Сменить адрес / код / режим") {
            Prefs.put(this, "mode", "")
            render()
        })
    }

    // ---------- экран ТЕЛЕФОНА ----------

    private fun phoneScreen() {
        root.addView(tv("Пульт родителя", 24f, true))
        statusV = tv("Подключение…", 18f)
        root.addView(statusV)
        kidsBox = LinearLayout(this)
        kidsBox.orientation = LinearLayout.VERTICAL
        root.addView(kidsBox)
        root.addView(btn("🔒 Заблокировать планшет") { send(JSONObject().put("t", "lock")) })
        root.addView(btn("🔓 Открыть планшет на 10 мин (время не идёт)") {
            send(JSONObject().put("t", "parent").put("min", 10))
        })
        root.addView(tv("Журнал", 18f, true))
        logV = tv("", 14f)
        root.addView(logV)
        root.addView(btn("Сменить адрес / код / режим") {
            polling = false
            Prefs.put(this, "mode", "")
            render()
        })
        sig = ""
    }

    private fun startPolling() {
        if (polling) return
        polling = true
        gen++
        val my = gen
        Thread {
            while (polling && my == gen) {
                val s = try { Net.getState(this@MainActivity) } catch (e: Exception) { null }
                ui.post { if (polling && my == gen) showState(s) }
                try { Thread.sleep(2500) } catch (e: InterruptedException) { }
            }
        }.start()
    }

    private fun fmt(sec: Int): String {
        val s = maxOf(0, sec)
        return String.format("%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    }

    private fun showState(s: JSONObject?) {
        if (s == null) {
            statusV.text = "Нет данных от планшета (включён ли он, есть ли интернет, верны ли адрес и код?)"
            return
        }
        val ka = s.optJSONArray("kids") ?: return
        val active = s.optString("active")
        val nowT = s.optLong("now")
        val open = s.optLong("parentUntil") > nowT
        var who = "никто (планшет заблокирован)"
        val newSig = StringBuilder()
        for (i in 0 until ka.length()) {
            val k = ka.getJSONObject(i)
            newSig.append(k.getString("id")).append(k.getString("name")).append(k.getInt("daily")).append(';')
            if (k.getString("id") == active) who = k.getString("name")
        }
        val age = (System.currentTimeMillis() - nowT) / 1000
        statusV.text = (if (open) "Планшет открыт родителем\n" else "") +
            "Сейчас сидит: " + who +
            (if (age > 20) "\n⚠ данные устарели на $age сек — планшет не на связи?" else "")
        if (newSig.toString() != sig) {
            sig = newSig.toString()
            buildKids(ka)
        }
        for (i in 0 until ka.length()) {
            val k = ka.getJSONObject(i)
            val id = k.getString("id")
            timeViews[id]?.text = "осталось " + fmt(k.getInt("left")) + (if (id == active) "   ● идёт" else "")
        }
        val la = s.optJSONArray("log")
        val sb = StringBuilder()
        if (la != null) {
            for (i in la.length() - 1 downTo maxOf(0, la.length() - 12)) sb.append(la.getString(i)).append('\n')
        }
        logV.text = sb.toString()
    }

    private fun buildKids(ka: JSONArray) {
        kidsBox.removeAllViews()
        timeViews.clear()
        for (i in 0 until ka.length()) {
            val k = ka.getJSONObject(i)
            val id = k.getString("id")
            val name = k.getString("name")
            val daily = k.getInt("daily")

            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(12), dp(12), dp(12), dp(12))
            card.setBackgroundColor(Color.parseColor("#E8E8E8"))
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.setMargins(0, dp(8), 0, dp(8))
            card.layoutParams = lp

            card.addView(tv("$name  (лимит $daily мин/день)", 20f, true))
            val t = tv("--", 28f, true)
            timeViews[id] = t
            card.addView(t)
            card.addView(btn("▶ Сейчас сидит: $name") {
                send(JSONObject().put("t", "active").put("kid", id))
            })
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.addView(btn("Штраф") { penalty(id, name) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(btn("Бонус") { bonus(id, name) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(btn("Ещё…") { more(id, name, daily) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            card.addView(row)
            kidsBox.addView(card)
        }
    }

    private fun send(o: JSONObject) {
        Thread {
            val r = Net.postCmd(this@MainActivity, o)
            ui.post { toast(if (r != null) "Отправлено (применится за ~3 сек)" else "Нет связи с интернетом/базой") }
        }.start()
    }

    private fun penalty(id: String, name: String) {
        val reasons = arrayOf("Маты", "Курение", "Грубость", "Другое")
        val mins = intArrayOf(15, 30, 60, 120)
        AlertDialog.Builder(this).setTitle("Штраф: $name — за что?").setItems(reasons) { _, i ->
            AlertDialog.Builder(this).setTitle("Сколько отнять?")
                .setItems(arrayOf("15 мин", "30 мин", "1 час", "2 часа")) { _, j ->
                    send(JSONObject().put("t", "adjust").put("kid", id).put("min", -mins[j]).put("why", reasons[i]))
                }.show()
        }.show()
    }

    private fun bonus(id: String, name: String) {
        val mins = intArrayOf(15, 30, 60, 120)
        AlertDialog.Builder(this).setTitle("Добавить время: $name")
            .setItems(arrayOf("+15 мин", "+30 мин", "+1 час", "+2 часа")) { _, j ->
                send(JSONObject().put("t", "adjust").put("kid", id).put("min", mins[j]).put("why", "Бонус"))
            }.show()
    }

    private fun more(id: String, name: String, daily: Int) {
        AlertDialog.Builder(this).setTitle(name)
            .setItems(arrayOf("Лимит на день (мин)", "Переименовать")) { _, i ->
                if (i == 0) {
                    askText("Лимит в минутах", daily.toString(), true) { v ->
                        val m = v.toIntOrNull()
                        if (m != null && m >= 0) send(JSONObject().put("t", "daily").put("kid", id).put("min", m))
                    }
                } else {
                    askText("Новое имя", name, false) { v ->
                        if (v.isNotBlank()) send(JSONObject().put("t", "rename").put("kid", id).put("name", v.trim()))
                    }
                }
            }.show()
    }

    private fun askText(title: String, def: String, numeric: Boolean, cb: (String) -> Unit) {
        val e = EditText(this)
        e.setText(def)
        if (numeric) e.inputType = InputType.TYPE_CLASS_NUMBER
        AlertDialog.Builder(this).setTitle(title).setView(e)
            .setPositiveButton("OK") { _, _ -> cb(e.text.toString()) }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
