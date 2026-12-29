package com.hasan.autocall

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.*
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val FIREBASE_URL = "https://hasan-auto-call-default-rtdb.firebaseio.com" // আপনার লিংক বসান
    private lateinit var webs: List<WebView>
    private lateinit var audioManager: AudioManager
    private var isSpeakerOn = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioManager.isSpeakerphoneOn = true

        // 1. RGB Title Animation
        val tvTitle = findViewById<TextView>(R.id.tvTitle)
        val colorAnim = ValueAnimator.ofObject(
            ArgbEvaluator(),
            Color.parseColor("#00FFCC"),
            Color.parseColor("#FF007F"),
            Color.parseColor("#FFFF00"),
            Color.parseColor("#00B0FF")
        )
        colorAnim.duration = 2500
        colorAnim.repeatCount = ValueAnimator.INFINITE
        colorAnim.repeatMode = ValueAnimator.REVERSE
        colorAnim.addUpdateListener { tvTitle.setTextColor(it.animatedValue as Int) }
        colorAnim.start()

        // 2. Register & Check Admin License
        registerDeviceAndCheckLicense()

        // 3. Setup 4 WebViews
        webs = listOf(
            findViewById(R.id.web1),
            findViewById(R.id.web2),
            findViewById(R.id.web3),
            findViewById(R.id.web4)
        )

        val desktopUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        webs.forEachIndexed { index, web ->
            web.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                userAgentString = desktopUA
                useWideViewPort = true
                loadWithOverviewMode = true
                mediaPlaybackRequiresUserGesture = false
            }
            web.webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    request.grant(request.resources) // মাইক ও অডিও পারমিশন অটো গ্রান্ট
                }
            }
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    injectMicAndAudioBooster(view)
                }
            }
            web.loadUrl("https://www.messenger.com/")
        }

        // 4. Global Controls
        findViewById<Button>(R.id.btnAllCall).setOnClickListener {
            webs.forEach { triggerMessengerAction(it, "CALL") }
            Toast.makeText(this, "All 4 Boxes Calling...", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnAllEnd).setOnClickListener {
            webs.forEach { triggerMessengerAction(it, "END") }
            Toast.makeText(this, "All 4 Calls Ended", Toast.LENGTH_SHORT).show()
        }

        // 5. Individual Box Controls
        val callBtns = listOf(R.id.call1, R.id.call2, R.id.call3, R.id.call4)
        val endBtns = listOf(R.id.end1, R.id.end2, R.id.end3, R.id.end4)
        val spkBtns = listOf(R.id.spk1, R.id.spk2, R.id.spk3, R.id.spk4)

        for (i in 0..3) {
            findViewById<Button>(callBtns[i]).setOnClickListener { triggerMessengerAction(webs[i], "CALL") }
            findViewById<Button>(endBtns[i]).setOnClickListener { triggerMessengerAction(webs[i], "END") }
            findViewById<Button>(spkBtns[i]).setOnClickListener {
                isSpeakerOn = !isSpeakerOn
                audioManager.isSpeakerphoneOn = isSpeakerOn
                val status = if (isSpeakerOn) "ON" else "OFF"
                Toast.makeText(this, "Box ${i + 1} Speaker $status", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // হাই সাউন্ড বুস্টার (মাইক + কল সাউন্ড ৩x বুস্ট)
    private fun injectMicAndAudioBooster(webView: WebView?) {
        val js = """
            (function() {
                if (window.hasanBoosterActive) return;
                window.hasanBoosterActive = true;
                try {
                    const origGetUserMedia = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
                    navigator.mediaDevices.getUserMedia = async function(constraints) {
                        const stream = await origGetUserMedia(constraints);
                        if (constraints && constraints.audio) {
                            const audioCtx = new (window.AudioContext || window.webkitAudioContext)();
                            const source = audioCtx.createMediaStreamSource(stream);
                            const gainNode = audioCtx.createGain();
                            gainNode.gain.value = 3.5; // 350% Mic Boost
                            const dest = audioCtx.createMediaStreamDestination();
                            source.connect(gainNode);
                            gainNode.connect(dest);
                            const boostedTrack = dest.stream.getAudioTracks()[0];
                            stream.getAudioTracks().forEach(t => stream.removeTrack(t));
                            stream.addTrack(boostedTrack);
                        }
                        return stream;
                    };
                } catch(e) {}
                // Incoming Audio Volume Boost
                setInterval(() => {
                    document.querySelectorAll('audio, video').forEach(el => {
                        el.volume = 1.0;
                    });
                }, 1500);
            })();
        """.trimIndent()
        webView?.evaluateJavascript(js, null)
    }

    private fun triggerMessengerAction(webView: WebView, action: String) {
        val js = if (action == "CALL") {
            """
            (function(){
                let btn = document.querySelector('[aria-label*="Audio call"], [aria-label*="Start a voice call"], [aria-label*="Answer"]');
                if(btn) btn.click();
            })();
            """.trimIndent()
        } else {
            """
            (function(){
                let btn = document.querySelector('[aria-label*="End call"], [aria-label*="Leave call"], [aria-label*="Decline"]');
                if(btn) btn.click();
            })();
            """.trimIndent()
        }
        webView.evaluateJavascript(js, null)
    }

    private fun registerDeviceAndCheckLicense() {
        val deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        val model = "${Build.MANUFACTURER} ${Build.MODEL}"
        val now = System.currentTimeMillis()

        thread {
            try {
                val url = URL("$FIREBASE_URL/devices/$deviceId.json")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                val response = conn.inputStream.bufferedReader().readText()

                if (response == "null") {
                    // প্রথমবার ইনস্টল করলে এডমিন প্যানেলে রেজিস্টার হবে (ডিফল্ট ৩০ দিন)
                    val json = JSONObject().apply {
                        put("model", model)
                        put("active", true)
                        put("expiry", now + (30L * 24 * 60 * 60 * 1000))
                        put("lastSeen", now)
                    }
                    val putConn = URL("$FIREBASE_URL/devices/$deviceId.json").openConnection() as HttpURLConnection
                    putConn.requestMethod = "PUT"
                    putConn.doOutput = true
                    putConn.outputStream.write(json.toString().toByteArray())
                    putConn.responseCode
                } else {
                    val obj = JSONObject(response)
                    val active = obj.optBoolean("active", true)
                    val expiry = obj.optLong("expiry", Long.MAX_VALUE)

                    if (!active || now > expiry) {
                        runOnUiThread {
                            AlertDialog.Builder(this)
                                .setTitle("Access Blocked")
                                .setMessage("আপনার অ্যাপের মেয়াদ শেষ অথবা এডমিন থেকে বন্ধ করা হয়েছে।")
                                .setCancelable(false)
                                .setPositiveButton("Exit") { _, _ -> finish() }
                                .show()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
