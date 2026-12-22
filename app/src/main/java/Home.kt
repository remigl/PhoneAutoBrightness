package fr.phoneauto.brightness

import android.app.Activity
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.provider.Settings.System as S
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

class Home:Activity(){
    private lateinit var body:LinearLayout
    private lateinit var info:TextView
    private lateinit var status:TextView
    private lateinit var toggle:Button
    private lateinit var details:TextView
    private var waiting=false
    private val observer=object:ContentObserver(Handler(Looper.getMainLooper())){
        override fun onChange(selfChange:Boolean) { refresh() }
    }
    private fun dp(i:Int)=(resources.displayMetrics.density*i).roundToInt()
    private fun label(title:String,size:Int=16)=TextView(this).apply {
        text=title
        textSize=size.toFloat()
        setTextColor(Color.parseColor(if(size>18) "#FFDA92" else "#E1E9EB"))
        setPadding(0,dp(10),0,dp(6))
        body.addView(this)
    }
    private fun action(title:String,fn:()->Unit)=Button(this).apply {
        text=title
        isAllCaps=false
        setOnClickListener { fn() }
        body.addView(this)
    }
    private fun slider(name:String,key:String,initial:Int,lower:Int=1,upper:Int=100):SeekBar {
        val caption=label("")
        return SeekBar(this).apply {
            min=lower
            max=upper
            progress=p.getInt(key,initial)
            minimumHeight=dp(48)
            contentDescription=name
            caption.text="$name   ·   $progress %"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(bar:SeekBar,v:Int,user:Boolean){
                    caption.text="$name   ·   $v %"
                    if(user) p.edit().putInt(key,v).apply()
                }
                override fun onStartTrackingTouch(bar:SeekBar){}
                override fun onStopTrackingTouch(bar:SeekBar){}
            })
            body.addView(this)
        }
    }
    private fun option(name:String,key:String) {
        body.addView(CheckBox(this).apply {
            text=name
            isChecked=p.getBoolean(key,false)
            setOnCheckedChangeListener { _,v -> p.edit().putBoolean(key,v).apply(); refresh() }
        })
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val root=ScrollView(this)
        root.setBackgroundColor(Color.rgb(15,27,34))
        root.setOnApplyWindowInsetsListener { v,insets ->
            v.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            insets
        }
        body=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(22),dp(18),dp(22),dp(32))
        }
        root.addView(body)
        setContentView(root)
        label("LUMINOSITÉ  /  ÉCRAN",14)
        info=label("",32)
        status=label("")
        toggle=action("Activer"){
            when {
                p.getBoolean("active",false) -> disable()
                S.canWrite(this) -> enable()
                else -> {
                    waiting=true
                    runCatching { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:$packageName"))) }
                        .onFailure { waiting=false; Live.show("Autorisez la modification dans les paramètres Android") }
                }
            }
            refresh()
        }
        label("Pour piloter tout l’écran, autorisez la modification des réglages système. À l’arrêt, le mode et la valeur précédents sont restaurés.",14)
        label("Profil",20)
        val menu=Spinner(this)
        menu.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,profiles.keys.toList())
        menu.setSelection(p.getInt("profile",0))
        menu.minimumHeight=dp(48)
        body.addView(menu)
        val curve=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        body.addView(curve)
        val parent=body
        body=curve
        label("Courbe croissante • les valeurs inférieures au point précédent sont relevées.",14)
        levels.forEachIndexed { i,lux -> slider("$lux lux","point$i",profiles.values.last()[i]) }
        body=parent
        menu.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(v:AdapterView<*>){}
            override fun onItemSelected(v:AdapterView<*>,item:View?,pos:Int,id:Long){
                curve.visibility=if(pos==5) View.VISIBLE else View.GONE
                p.edit().putInt("profile",pos).apply()
            }
        }
        slider("Sensibilité","sense",60)
        slider("Vitesse de transition","speed",55)
        slider("Minimum","min",1,1,p.getInt("max",100))
        val floor=body.getChildAt(body.childCount-1) as SeekBar
        val ceiling=slider("Maximum","max",100,floor.progress)
        val limits=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
            if(key=="min") ceiling.min=floor.progress
            if(key=="max") floor.max=ceiling.progress
        }
        floor.tag=limits
        p.registerOnSharedPreferenceChangeListener(limits)
        label("Options",20)
        details=label("",14)
        option("Reprendre après redémarrage","boot")
        option("Afficher le diagnostic","diag")
        action("Effacer les corrections apprises"){
            val edit=p.edit()
            p.all.keys.filter { it.startsWith("bias") }.forEach { edit.remove(it) }
            edit.apply()
            Toast.makeText(this,"Corrections effacées",Toast.LENGTH_SHORT).show()
        }
        action("Paramètres de l’application"){
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName"))) }
        }
        if(light==null) action("Réglages de l’écran Android"){ runCatching { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) } }
    }
    private fun refresh(){
        val active=p.getBoolean("active",false)
        val b=read(S.SCREEN_BRIGHTNESS)
        val pct=if(b in 0..255) "${(b/2.55f).roundToInt()} %" else "—"
        val lux=if(Live.lux.isFinite()) Live.lux.roundToInt().toString() else "—"
        info.text="$pct   ·   $lux lux"
        status.text=when {
            light==null -> "Capteur absent • utilisez les réglages Android"
            active && !Live.running -> "Service en attente ou interrompu"
            else -> Live.status
        }
        toggle.text=if(active) "Désactiver" else "Activer"
        toggle.isEnabled=active || light!=null
        details.visibility=if(p.getBoolean("diag",false)) View.VISIBLE else View.GONE
        details.text="${light?.name ?: "Sans capteur"}\n${Live.events} mesures • ${Live.writes} écritures depuis le lancement"
    }
    override fun onResume(){
        super.onResume()
        Live.change=::refresh
        contentResolver.registerContentObserver(S.getUriFor(S.SCREEN_BRIGHTNESS),false,observer)
        if(waiting && S.canWrite(this)) enable()
        waiting=false
        if(!p.getBoolean("active",false)) restore()
        else if(!S.canWrite(this)) disable()
        refresh()
    }
    override fun onPause(){
        Live.change=null
        contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }
}
