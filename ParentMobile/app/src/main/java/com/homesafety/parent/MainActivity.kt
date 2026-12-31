package com.homesafety.parent

import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.Socket
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private lateinit var ip: EditText; private lateinit var key: EditText; private lateinit var domains: EditText
    private lateinit var apps: EditText; private lateinit var status: TextView
    private lateinit var uninstallProtection: CheckBox; private lateinit var hideLauncher: CheckBox
    private val port = 8743
    @Volatile private var activeIp: String = ""
    @Volatile private var activeKey: String = ""
    private fun request(data: JSONObject): JSONObject {
        Socket(activeIp, port).use { s ->
            s.soTimeout = 16000
            s.getOutputStream().write((data.toString()+"\n").toByteArray())
            return JSONObject(s.getInputStream().bufferedReader().readLine())
        }
    }
    private fun payload(command: String) = JSONObject().put("command",command).put("pairing_key",activeKey)
    private fun run(label: String, block: () -> JSONObject) {
        activeIp = ip.text.toString().trim()
        activeKey = key.text.toString().trim()
        status.text = "$label…"
        thread {
            try { val result=block(); runOnUiThread { if(result.has("pairing_key")) key.setText(result.optString("pairing_key")); status.text=result.toString() } }
            catch(e: Exception) { runOnUiThread { status.text="Connection failed: ${e.message}" } }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(28,32,28,24); setBackgroundColor(Color.rgb(240,245,249)) }
        root.addView(TextView(this).apply { text="HOME SAFETY"; textSize=24f; setTextColor(Color.rgb(16,42,67)); setTypeface(null,1) })
        root.addView(TextView(this).apply { text="PARENT MOBILE CONTROL  •  SAME WI-FI"; textSize=11f; setTextColor(Color.DKGRAY); setPadding(0,4,0,18) })
        val prefs=getSharedPreferences("parent_profile", MODE_PRIVATE)
        ip=field("Child phone IP address",root).apply { setText(prefs.getString("ip", "")) }
        key=field("8-digit pairing key",root).apply { setText(prefs.getString("key", "")) }
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        row.addView(action("Pair / reconnect") { run("Pairing") { request(payload("PAIR").put("parent_id","parent-mobile")) } },LinearLayout.LayoutParams(0,-2,1f))
        row.addView(action("Phone status") { run("Checking") { request(payload("GET_STATUS")) } },LinearLayout.LayoutParams(0,-2,1f)); root.addView(row)
        root.addView(action("Load installed apps") { run("Loading apps") {
            val result=request(payload("GET_APPS"))
            val lines=mutableListOf<String>(); val list=result.optJSONArray("apps") ?: JSONArray()
            for(i in 0 until list.length()){ val a=list.getJSONObject(i); lines.add(a.getString("package")+"="+(if(a.optBoolean("allowed",true))"allow" else "block")) }
            runOnUiThread { apps.setText(lines.joinToString("\n")) }
            result
        } })
        apps=EditText(this).apply { hint="App rules, one per line:\ncom.facebook.katana=block\norg.telegram.messenger=allow"; minLines=5; gravity=Gravity.TOP; setTextSize(13f); setText(prefs.getString("apps", "")) }; root.addView(apps)
        domains=EditText(this).apply { hint="Allowed domains for Home Safety Browser, one per line:\nexample.com\nyoutube.com"; minLines=5; gravity=Gravity.TOP; setTextSize(13f); setText(prefs.getString("domains", "")) }; root.addView(domains)
        root.addView(TextView(this).apply { text="PARENT-ONLY DEVICE PROTECTION"; textSize=12f; setTextColor(Color.rgb(16,42,67)); setPadding(0,14,0,4) })
        uninstallProtection=CheckBox(this).apply { text="Block Home Safety uninstall (Device Owner required)"; isChecked=prefs.getBoolean("uninstall",false) }
        hideLauncher=CheckBox(this).apply { text="Hide Home Safety launcher icon (Device Owner required)"; isChecked=prefs.getBoolean("hide",false) }
        root.addView(uninstallProtection); root.addView(hideLauncher)
        val persist = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { prefs.edit().putString("ip",ip.text.toString()).putString("key",key.text.toString()).putString("apps",apps.text.toString()).putString("domains",domains.text.toString()).putBoolean("uninstall",uninstallProtection.isChecked).putBoolean("hide",hideLauncher.isChecked).apply() }
            override fun afterTextChanged(s: Editable?) {}
        }
        ip.addTextChangedListener(persist); key.addTextChangedListener(persist); apps.addTextChangedListener(persist); domains.addTextChangedListener(persist)
        val saveProtection = { prefs.edit().putBoolean("uninstall",uninstallProtection.isChecked).putBoolean("hide",hideLauncher.isChecked).apply() }
        uninstallProtection.setOnCheckedChangeListener { _, _ -> saveProtection() }
        hideLauncher.setOnCheckedChangeListener { _, _ -> saveProtection() }
        root.addView(action("Save & push app / website rules") {
            // Read widgets on the UI thread; only immutable text snapshots enter the worker.
            val appText = apps.text.toString()
            val domainText = domains.text.toString()
            val uninstallValue = uninstallProtection.isChecked
            val hideValue = hideLauncher.isChecked
            run("Pushing rules") {
                val appObj=JSONObject(); appText.lines().forEach { line -> if(line.contains("=")){ val p=line.substringBefore('=').trim(); val v=line.substringAfter('=').trim().equals("allow",true); if(p.isNotEmpty()) appObj.put(p,v) } }
                val arr=JSONArray(); domainText.lines().map{it.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':').removePrefix("www.").trim('.')}.filter{it.contains('.')}.distinct().forEach{arr.put(it)}
                val configResult=request(payload("SET_CONFIG").put("app_rules",appObj).put("allowed_domains",arr).put("browsing_filter_enabled",true))
                if (!configResult.optBoolean("ok",false)) return@run configResult
                request(payload("SET_PROTECTION")
                    .put("uninstall_protection",uninstallValue)
                    .put("hide_icon",hideValue))
            }
        })
        root.addView(action("Reset pairing key") { run("Resetting") { request(payload("RESET_PAIRING").put("parent_id","parent-mobile")) } })
        status=TextView(this).apply { text="Ready • connect both phones to the same Wi-Fi"; setTextColor(Color.rgb(20,90,75)); setPadding(0,16,0,0); textSize=12f }; root.addView(status)
        val scroll=ScrollView(this); scroll.addView(root); setContentView(scroll)
    }
    private fun field(label:String, root:LinearLayout): EditText { root.addView(TextView(this).apply{text=label;textSize=12f;setTextColor(Color.DKGRAY);setPadding(0,6,0,2)}); return EditText(this).also { it.singleLine=true; it.textSize=14f; root.addView(it) } }
    private fun action(label:String, click:()->Unit)=Button(this).apply { text=label; isAllCaps=false; setOnClickListener{click()} }
}
