package fr.phoneauto.brightness

import android.app.*
import android.content.*
import android.database.ContentObserver
import android.hardware.*
import android.os.*
import android.provider.Settings.System as S
import android.service.quicksettings.*
import kotlin.math.*

val Context.p get() = getSharedPreferences("light",0)
fun Context.read(key:String) = S.getInt(contentResolver,key,-1)
fun Context.write(key:String,v:Int) = runCatching {
    S.canWrite(this) && S.putInt(contentResolver,key,v)
}.getOrDefault(false)
val Context.light get() = getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_LIGHT)
object Live {
    var running=false
    var status="Désactivé"
    var lux=Float.NaN
    var events=0
    var writes=0
    var change:(()->Unit)?=null
    fun show(msg:String) { status=msg; change?.invoke() }
}
fun Context.restore() {
    if (!p.contains("before")) return
    if (write(S.SCREEN_BRIGHTNESS,p.getInt("before",128)) &&
        write(S.SCREEN_BRIGHTNESS_MODE,p.getInt("mode",1))) {
        p.edit().remove("before").remove("mode").commit()
    } else Live.show("Restauration en attente • autorisez les réglages")
}
fun Context.disable() {
    p.edit().putBoolean("active",false).commit()
    stopService(Intent(this,Control::class.java))
    Live.show("Désactivé")
    restore()
}
fun Context.enable() {
    if (!S.canWrite(this)) return Live.show("Autorisation requise")
    if (light==null) return Live.show("Capteur indisponible")
    p.edit().putBoolean("active",true).commit()
    runCatching { startForegroundService(Intent(this,Control::class.java)) }
        .onFailure { disable(); Live.show("Démarrage refusé • ouvrez l’application") }
}
class Boot:BroadcastReceiver() {
    override fun onReceive(c:Context,i:Intent) {
        if(i.action!=Intent.ACTION_BOOT_COMPLETED || !c.p.getBoolean("active",false)) return
        if(c.p.getBoolean("boot",false)) c.enable() else c.disable()
    }
}
class Quick:TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state=if(Live.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
    override fun onClick() {
        if(p.getBoolean("active",false)) disable()
        else if(S.canWrite(this) && light!=null) enable()
        else {
            val i=Intent(this,Home::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if(Build.VERSION.SDK_INT>=34) startActivityAndCollapse(PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_IMMUTABLE))
            else startActivityAndCollapse(i)
        }
        qsTile?.apply { state=if(p.getBoolean("active",false)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() }
    }
}
class Control:Service(), SensorEventListener {
    private val h=Handler(Looper.getMainLooper())
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private var filter=Filter()
    private var expected=-1
    private var goal=0
    private val subscription = Subscription(
        { us -> sensors.registerListener(this, light, us) },
        { sensors.unregisterListener(this) }
    )
    private var hot=false
    private var thermalCleanup:(()->Unit)?=null
    private var hold=false
    private var conflictAt=-60000L
    private var pending=false
    private val profile get()=p.getInt("profile",0)
    private fun allowed()=Live.running && !hot && power.isInteractive && p.getBoolean("active",false)
    private fun fail(msg:String) { disable(); Live.show(msg) }
    private val screen=object:BroadcastReceiver(){
        override fun onReceive(c:Context,i:Intent) { resumeSensor() }
    }
    private val settings:ContentObserver=object:ContentObserver(h){
        override fun onChange(selfChange:Boolean) {
            if(!allowed()) return
            if(read(S.SCREEN_BRIGHTNESS_MODE)==0 && read(S.SCREEN_BRIGHTNESS)==expected) return
            hold=true
            h.removeCallbacks(release)
            h.removeCallbacks(step)
            h.removeCallbacks(external)
            h.postDelayed(external,900)
        }
    }
    private val release=Runnable { hold=false; adjust() }
    private val external=Runnable {
        if(!allowed()) return@Runnable
        h.removeCallbacks(release)
        val now=SystemClock.elapsedRealtime()
        if(read(S.SCREEN_BRIGHTNESS_MODE)!=0) {
            if(now-conflictAt<60000) {
                p.edit().remove("before").remove("mode").apply()
                fail("Mode automatique Android réactivé")
                return@Runnable
            }
            conflictAt=now
            if(!write(S.SCREEN_BRIGHTNESS_MODE,0)) return@Runnable fail("Mode manuel refusé")
        } else {
            val actual=read(S.SCREEN_BRIGHTNESS)
            if(actual in 1..255 && filter.value.isFinite() && !power.isPowerSaveMode && actual!=expected) {
                val i=levels.indices.minBy { abs(ln(1f+levels[it])-ln(1f+filter.value)) }
                val key="bias$profile.$i"
                p.edit().putInt(key,learn(p.getInt(key,0),((actual-desired())/2.55f).roundToInt())).apply()
            }
        }
        expected=read(S.SCREEN_BRIGHTNESS)
        Live.show("Réglage externe • pause de 20 s")
        h.postDelayed(release,20000)
    }
    private val prefs=SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
        if(key=="profile") rate(false)
        if(key!="active") adjust()
    }
    override fun onBind(i:Intent):IBinder?=null
    override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int {
        if(!p.getBoolean("active",false)) { stopSelf(); return START_NOT_STICKY }
        if(Live.running) return START_STICKY
        runCatching {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("light","Pilotage de l’écran",NotificationManager.IMPORTANCE_LOW))
            val open=PendingIntent.getActivity(this,1,Intent(this,Home::class.java),PendingIntent.FLAG_IMMUTABLE)
            startForeground(1,Notification.Builder(this,"light").setSmallIcon(R.drawable.sun)
                .setContentTitle("Luminosité automatique").setContentText("Touchez pour régler ou arrêter")
                .setContentIntent(open).setOngoing(true).build())
            check(S.canWrite(this) && light!=null)
            val mode=read(S.SCREEN_BRIGHTNESS_MODE)
            expected=read(S.SCREEN_BRIGHTNESS)
            check(mode in 0..1 && expected in 0..255)
            if(!p.contains("before")) check(p.edit().putInt("before",expected).putInt("mode",mode).commit())
            registerReceiver(screen,IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            })
            for(key in listOf(S.SCREEN_BRIGHTNESS,S.SCREEN_BRIGHTNESS_MODE))
                contentResolver.registerContentObserver(S.getUriFor(key),false,settings)
            p.registerOnSharedPreferenceChangeListener(prefs)
            if(Build.VERSION.SDK_INT>=29) {
                hot=power.currentThermalStatus>=PowerManager.THERMAL_STATUS_SEVERE
                val listener=PowerManager.OnThermalStatusChangedListener {
                    hot=it>=PowerManager.THERMAL_STATUS_SEVERE
                    resumeSensor()
                }
                power.addThermalStatusListener(listener)
                thermalCleanup={ power.removeThermalStatusListener(listener) }
            }
            Live.running=true
            resumeSensor()
        }.onFailure { fail("Service indisponible • vérifiez les autorisations") }
        return if(Live.running && p.getBoolean("active",false)) START_STICKY else START_NOT_STICKY
    }
    private fun resumeSensor(){
        h.removeCallbacksAndMessages(null)
        hold=false; pending=false
        subscription.stop()
        filter=Filter()
        Live.lux=Float.NaN
        if(!allowed()) return Live.show(if(hot) "Pause thermique" else "En veille")
        if(!S.canWrite(this) || (read(S.SCREEN_BRIGHTNESS_MODE)!=0 && !write(S.SCREEN_BRIGHTNESS_MODE,0)))
            return fail("Accès aux réglages perdu")
        expected=read(S.SCREEN_BRIGHTNESS)
        Live.show("En attente du capteur")
        rate(true)
    }
    private val slow=Runnable { rate(false) }
    private fun rate(fast:Boolean){
        if(!allowed()) return
        val us=when {
            power.isPowerSaveMode || profile==1 -> 800000
            fast -> 120000
            else -> 500000
        }
        val onChange = light?.reportingMode == Sensor.REPORTING_MODE_ON_CHANGE
        if (!subscription.request(us, onChange)) return fail("Capteur inaccessible")
        if (onChange) return
        if(fast) { h.removeCallbacks(slow); h.postDelayed(slow,3500) }
    }
    override fun onAccuracyChanged(s:Sensor?,a:Int) {}
    private val settle=Runnable { pending=false; adjust() }
    override fun onSensorChanged(e:SensorEvent){
        if(!allowed()) return
        Live.events++
        val x=e.values[0]
        if(!x.isFinite() || x<0 || x>e.sensor.maximumRange) return
        Live.lux=x
        val old=filter.value
        if(!filter.accept(x,p.getInt("sense",60))) return
        rate(true)
        if(!pending) {
            pending=true
            h.postDelayed(settle,if(x>old || old.isNaN()) 130L else 440L)
        }
    }
    private fun desired():Int {
        val base=profiles.values.elementAt(profile)
        var last=1
        val points=base.mapIndexed { i,v ->
            val custom=if(profile==5) p.getInt("point$i",v) else v
            last=(custom+p.getInt("bias$profile.$i",0)).coerceIn(last,100)
            last
        }
        return target(filter.value,points,p.getInt("min",1),p.getInt("max",100))
    }
    private fun adjust(){
        if(!allowed() || hold || pending || !filter.value.isFinite()) return
        goal=desired()
        Live.show("Actif")
        h.removeCallbacks(step)
        if(abs(goal-expected)>=3 || expected !in (p.getInt("min",1)*2.55f).roundToInt()..(p.getInt("max",100)*2.55f).roundToInt()) step.run()
    }
    private val step:Runnable=object:Runnable {
        override fun run(){
            if(!allowed() || hold || goal==expected) return
            if(!S.canWrite(this@Control)) return fail("Autorisation retirée")
            if(read(S.SCREEN_BRIGHTNESS)!=expected || read(S.SCREEN_BRIGHTNESS_MODE)!=0) return settings.onChange(false)
            val stride=3+p.getInt("speed",55)/5
            val next=expected+(goal-expected).coerceIn(-stride,stride*2)
            if(!write(S.SCREEN_BRIGHTNESS,next)) return fail("Écriture refusée")
            expected=next
            Live.writes++
            if(goal!=expected) h.postDelayed(this,85) else Live.change?.invoke()
        }
    }
    override fun onDestroy(){
        Live.running=false
        subscription.stop()
        thermalCleanup?.invoke()
        runCatching { unregisterReceiver(screen) }
        contentResolver.unregisterContentObserver(settings)
        p.unregisterOnSharedPreferenceChangeListener(prefs)
        h.removeCallbacksAndMessages(null)
        Live.lux=Float.NaN
        Live.change?.invoke()
        super.onDestroy()
    }
}
