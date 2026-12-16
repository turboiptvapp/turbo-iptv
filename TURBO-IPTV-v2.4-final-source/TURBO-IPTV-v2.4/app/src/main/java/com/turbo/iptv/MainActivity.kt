package com.turbo.iptv

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.*
import android.view.View
import android.view.ViewGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder

class MainActivity : Activity() {
 data class Entry(val name:String,val url:String,val type:String,val group:String="",val seriesId:String="",val image:String="",val id:String="")
 private val categoryNames=mutableMapOf<String,String>()
 private var visibleItems:List<Entry> = emptyList()
 private var activeGroup:String?=null
 private var categoryView:ListView?=null
 private var contentView:AbsListView?=null
 private var refreshRecent:(()->Unit)?=null
 private var restoreBrowse:(()->Unit)?=null
 private var returnPlayback:(()->Unit)?=null
 private var loginDraft=false
 private var draftCode=false
 private var draftRaw=""
 private fun restoreScreen(root:View, focus:View?){rotationPlayback=false;if(mobile())requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;savePosition();retryHandler.removeCallbacks(positionTick);nextDialog?.dismiss();nextEpisode=null;player?.release();player=null;playing=false;overlay=null;(root.parent as? ViewGroup)?.removeView(root);setContentView(root);focus?.requestFocus()}

 private var current:Entry?=null
 private var overlay:View?=null
 private lateinit var playbackRoot:FrameLayout
 private val images=object:android.util.LruCache<String,android.graphics.Bitmap>(minOf(24*1024*1024,(Runtime.getRuntime().maxMemory()/8).toInt())){override fun sizeOf(key:String,value:android.graphics.Bitmap)=value.allocationByteCount}
 private val retryHandler=android.os.Handler(android.os.Looper.getMainLooper())
 private var foreground=true
 private fun installRetry(p:ExoPlayer, isPreview:Boolean){
    var attempts=0
    var pending:Runnable?=null
    fun active()=foreground&&!isDestroyed&&(if(isPreview) preview===p else player===p)
    p.addListener(object:androidx.media3.common.Player.Listener{
      override fun onMediaItemTransition(item:MediaItem?,reason:Int){pending?.let{retryHandler.removeCallbacks(it)};pending=null;attempts=0}
      override fun onPlaybackStateChanged(state:Int){if(state==androidx.media3.common.Player.STATE_READY){pending?.let{retryHandler.removeCallbacks(it)};pending=null;attempts=0}}
      override fun onPlayerError(error:androidx.media3.common.PlaybackException){
        if(!active() || error.errorCode !in 2000..2002)return
        pending?.let{retryHandler.removeCallbacks(it)}
        val item=p.currentMediaItem?:return
        val delay=minOf(30000L,2000L*(1L shl minOf(attempts++,4)))
        val task=Runnable{pending=null;if(active()&&p.currentMediaItem==item&&p.playWhenReady){p.prepare()}}
        pending=task;retryHandler.postDelayed(task,delay)
      }
    })
 }

 private val searchPool=java.util.concurrent.Executors.newSingleThreadExecutor()
 private val imagePool=java.util.concurrent.Executors.newFixedThreadPool(4)
 private val entries=mutableListOf<Entry>()
 private lateinit var body:LinearLayout
 private lateinit var menu:LinearLayout
 private var player:ExoPlayer?=null
 private var preview:ExoPlayer?=null
 private fun stopPreview(){preview?.release();preview=null}
 private var playing=false
 private var tab="Ana Sayfa"
 private var homeSelection=0
 private val recentGroup="\u0000turbo_recent"
 private fun historyKey(type:String)="history_v2_"+type+"_"+sessionServer+"_"+sessionUser
 private fun entryKey(e:Entry)=when{e.seriesId.isNotBlank()->"series:"+e.seriesId;e.id.isNotBlank()->"id:"+e.id;else->"url:"+e.url}
 private fun history(type:String):List<String>{val a=runCatching{JSONArray(prefs.getString(historyKey(type),"[]")?:"[]")}.getOrElse{JSONArray()};return (0 until a.length()).map{a.optString(it)}}
 private fun rememberEntry(e:Entry){if(e.type !in listOf("Film","Dizi","Canlı TV"))return;val k=entryKey(e);val list=(listOf(k)+history(e.type).filter{it!=k}).take(12);prefs.edit().putString(historyKey(e.type),JSONArray(list).toString()).apply()}
 private var generation=0
 private var authenticated=false
 private var accountInfo:JSONObject?=null
 private var sessionServer=""
 private var sessionUser=""
 private var sessionPass=""
 private var remember=true
 private val serverCodes=mapOf("030" to "http://yme.73952841.xyz:2086")
 private fun daysLeft():Long?=accountInfo?.optString("exp_date")?.toLongOrNull()?.takeIf{it>0}?.let{ kotlin.math.ceil((it-System.currentTimeMillis()/1000.0)/86400.0).toLong() }
 private fun expiryText():String=accountInfo?.optString("exp_date")?.toLongOrNull()?.takeIf{it>0}?.let{java.text.SimpleDateFormat("dd.MM.yyyy",java.util.Locale.getDefault()).format(java.util.Date(it*1000))}?:"Belirtilmemiş"
 private var subscriptionWarningShown=false
 private fun subscriptionWarning(){
    if(subscriptionWarningShown || tab!="Ana Sayfa" || isFinishing || isDestroyed)return
    val expiry=accountInfo?.optString("exp_date")?.toLongOrNull()?.takeIf{it>0}?:return
    val days=daysLeft()?:return
    if(days>7 || expiry<=System.currentTimeMillis()/1000L)return
    subscriptionWarningShown=true
    val language=when(prefs.getString("language","Türkçe")){"English"->1;"Deutsch"->2;"Français"->3;else->0}
    val d=android.app.Dialog(this)
    val c=column().apply{gravity=17;setPadding(dp(24),dp(18),dp(24),dp(18));background=GradientDrawable().apply{setColor(0xff08152d.toInt());cornerRadius=dp(18).toFloat();setStroke(dp(3),0xffff3445.toInt())}}
    fun line(value:String,size:Float,color:Int=Color.WHITE){add(c,label("",size).apply{text=value;gravity=17;setTextColor(color)})}
    line(arrayOf("ABONELİK SÜRENİZ DOLMAK ÜZERE!","YOUR SUBSCRIPTION IS ABOUT TO EXPIRE!","IHR ABONNEMENT LÄUFT BALD AB!","VOTRE ABONNEMENT EXPIRE BIENTÔT !")[language],26f,0xffff626b.toInt())
    line(arrayOf("Bitiş tarihi: ","Expiry date: ","Ablaufdatum: ","Date d’expiration : ")[language]+expiryText(),22f)
    line(arrayOf("Kalan süre: $days gün","Remaining: $days days","Verbleibend: $days Tage","Temps restant : $days jours")[language],25f,Color.YELLOW)
    line(arrayOf("Lütfen IPTV sağlayıcınız ile iletişime geçiniz.","Please contact your IPTV provider.","Bitte kontaktieren Sie Ihren IPTV-Anbieter.","Veuillez contacter votre fournisseur IPTV.")[language],20f)
    val ok=button("TAMAM"){d.dismiss()};add(c,ok)
    d.setContentView(c);d.setCancelable(false)
    d.window?.setBackgroundDrawableResource(android.R.color.transparent)
    d.show();d.window?.setLayout((resources.displayMetrics.widthPixels*0.65f).toInt(),-2);ok.requestFocus()
 }
 private var listsCurrent=false
 private fun panel(focused:Boolean=false)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0xff192535.toInt(),0xff060a12.toInt(),0xff101c2b.toInt())).apply{cornerRadius=dp(14).toFloat();setStroke(dp(if(focused)3 else 1),if(focused)0xffff3445.toInt() else 0xff52728b.toInt())}
 private fun dashboard(){
    body.background=backdrop()
    val logo=brand()
    body.addView(logo,LinearLayout.LayoutParams(-1,0,0.62f))
    val row=LinearLayout(this)
    val names=listOf("CANLI TV","FİLMLER","DİZİLER","AYARLAR")
    val pages=listOf("Canlı TV","Film","Dizi","Ayarlar")
    val art=listOf(R.drawable.tile_live,R.drawable.tile_movie,R.drawable.tile_series,R.drawable.tile_settings)
    var first:View?=null
    for(i in names.indices){
        val item=column().apply{isFocusable=true;isClickable=true;gravity=17;background=panel();setPadding(dp(6),dp(6),dp(6),dp(6));contentDescription=names[i]}
        item.addView(ImageView(this).apply{setImageResource(art[i]);scaleType=ImageView.ScaleType.CENTER_CROP},LinearLayout.LayoutParams(-1,0,1f))
        item.addView(label(names[i],20f).apply{gravity=17;typeface=Typeface.DEFAULT_BOLD;maxLines=1},LinearLayout.LayoutParams(-1,-2))
        item.setOnFocusChangeListener{v,focused->v.background=panel(focused)}
        item.setOnClickListener{homeSelection=i;show(pages[i])}
        row.addView(item,LinearLayout.LayoutParams(0,-1,1f).apply{setMargins(dp(5),dp(8),dp(5),dp(8))})
        if(i==homeSelection)first=item
    }
    body.addView(row,LinearLayout.LayoutParams(-1,0,1f))
    val days=daysLeft()
    val footer=LinearLayout(this).apply {
        gravity=17
        background=GradientDrawable().apply {
            setColor(0xff08152d.toInt());cornerRadius=dp(12).toFloat()
            setStroke(dp(2),0xff438dff.toInt())
        }
    }
    val fields=listOf("Kullanıcı: $sessionUser","Bitiş: ${expiryText()}",
        days?.let{"Kalan: $it gün"}?:"Kalan: —",
        if(listsCurrent)"Liste güncel ✓" else "Liste eksik")
    for((i,value) in fields.withIndex()){
        val field=label(value,14f).apply {
            gravity=17;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
            if(i==3)setTextColor(if(listsCurrent)0xff49ef86.toInt() else Color.YELLOW)
            if(i==2&&days!=null&&days<=7)setTextColor(if(days<=2)red else Color.YELLOW)
        }
        footer.addView(field,LinearLayout.LayoutParams(0,-2,1f))
    }
    val wifi=label("",24f).apply{gravity=17};footer.addView(wifi,LinearLayout.LayoutParams(0,-2,1f)); fun updateWifi(){if(!wifi.isAttachedToWindow)return; val cm=getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager; val caps=cm.getNetworkCapabilities(cm.activeNetwork); val level=runCatching{val wm=applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager; android.net.wifi.WifiManager.calculateSignalLevel(wm.connectionInfo.rssi,4)}.getOrDefault(0); wifi.text=when{caps==null->"×";caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)->"LAN";else->"◔"+"▂▄▆".take(level)};wifi.setTextColor(if(caps==null)Color.RED else if(caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)||level>=2)0xff49ef86.toInt() else if(level==1)Color.YELLOW else Color.RED);wifi.postDelayed({updateWifi()},2000)};wifi.post{updateWifi()}; body.addView(footer,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
    first?.requestFocus()
 }

 private var loginStatus:TextView?=null
 private var intro:android.media.MediaPlayer?=null
 private var loadingBar:ProgressBar?=null
 private var loadingText:TextView?=null
 private fun stopIntro(){intro?.release();intro=null}
 private fun loadingScreen(){val root=FrameLayout(this); val art=ImageView(this).apply{setImageResource(R.drawable.splash19);scaleType=ImageView.ScaleType.FIT_XY};root.addView(art,FrameLayout.LayoutParams(-1,-1));val light=object:View(this){val paint=android.graphics.Paint(3);override fun onDraw(c:android.graphics.Canvas){super.onDraw(c);val x=(android.os.SystemClock.uptimeMillis()%1400)/1400f*width;val y=height*.70f;paint.shader=null;paint.color=0xffdce8fa.toInt();paint.textSize=height*.068f;paint.typeface=Typeface.create("sans-serif",Typeface.BOLD_ITALIC);paint.textAlign=android.graphics.Paint.Align.CENTER;val version=packageManager.getPackageInfo(packageName,0).versionName;c.drawText("Player v$version",width*.5f,height*.552f,paint);paint.shader=android.graphics.LinearGradient(x-width*.23f,y,x,y,intArrayOf(Color.TRANSPARENT,0xff0088ff.toInt(),Color.RED,Color.WHITE),null,android.graphics.Shader.TileMode.CLAMP);paint.strokeWidth=dp(5).toFloat();c.drawLine(x-width*.23f,y,x,y,paint);postInvalidateOnAnimation()}};root.addView(light,FrameLayout.LayoutParams(-1,-1));setContentView(root);loginStatus=null}
 private fun progress(token:Int,p:Int,text:String){runOnUiThread{if(token==generation&&!isDestroyed){loadingBar?.progress=p;loadingText?.text=(if(p>=20)"Giriş başarılı • " else "")+text+" • %$p"}}}
 private val prefs by lazy { getSharedPreferences("turbo",MODE_PRIVATE) }
 private val red=Color.rgb(195,28,43)
 private fun mobile()=!(packageManager.hasSystemFeature("android.software.leanback") || (getSystemService(UI_MODE_SERVICE) as android.app.UiModeManager).currentModeType==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION)
 private fun systemStatus(){var cpuTime=android.os.Process.getElapsedCpuTime();var wallTime=android.os.SystemClock.elapsedRealtime();var cpu="Ölçülüyor...";val c=column();val t=label("",18f);add(c,t);val d=TurboDialogBuilder().setTitle("Sistem Durumu").setView(c).setNegativeButton("Geri",null).create();fun tick(){if(!d.isShowing)return;val am=getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager;val m=android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(m);val nowCpu=android.os.Process.getElapsedCpuTime();val nowWall=android.os.SystemClock.elapsedRealtime();if(nowWall>wallTime){cpu="%"+((nowCpu-cpuTime)*100.0/(nowWall-wallTime)/Runtime.getRuntime().availableProcessors().coerceAtLeast(1)).coerceIn(0.0,100.0).toInt();cpuTime=nowCpu;wallTime=nowWall};val used=m.totalMem-m.availMem;val percent=if(m.totalMem>0)used*100/m.totalMem else 0;val mem=android.os.Debug.MemoryInfo();android.os.Debug.getMemoryInfo(mem);val cm=getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager;t.text="RAM: %$percent\nToplam: ${m.totalMem/1048576} MB\nKullanılan: ${used/1048576} MB\nBoş: ${m.availMem/1048576} MB\nUygulama PSS: ${mem.totalPss/1024} MB\nUygulama CPU (tüm çekirdeklere göre): $cpu\nAfiş önbelleği: ${images.size()/1048576} MB\nBağlantı: ${if(cm.activeNetwork!=null) "Bağlı" else "Yok"}";t.setTextColor(if(percent>80)Color.RED else if(percent>=60)Color.YELLOW else 0xff49ef86.toInt());t.postDelayed({tick()},3000)};d.show();tick()}
 private var sleepTask:Runnable?=null
 private var nextEpisode:(()->Unit)?=null
 private var nextDialog:android.app.Dialog?=null
 private fun positionKey(e:Entry)="position_"+sessionServer+"_"+sessionUser+"_"+e.type+"_"+(e.id.ifBlank{e.url.substringAfterLast('/')})
 private fun savePosition(){val e=current?:return;val p=player?:return;if(e.type!="Canlı TV"&&p.currentPosition>0){val done=p.duration>0&&p.currentPosition>=p.duration-3000;prefs.edit().putLong(positionKey(e),if(done)0 else p.currentPosition).apply()}}
 private val positionTick=object:Runnable{override fun run(){if(playing&&foreground){savePosition();retryHandler.postDelayed(this,5000)}}}
 private fun support(){val c=column();c.addView(ImageView(this).apply{setImageResource(R.drawable.support_qr);scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(-1,dp(200)));add(c,label("QR kodu telefonunuzla okutunuz",16f));add(c,button("E-posta Gönder"){try{startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO,android.net.Uri.parse("mailto:gokann3510@gmail.com?subject=TURBO%20IPTV%20Teknik%20Destek")))}catch(_:Exception){msg("E-posta uygulaması bulunamadı; QR kodunu okutunuz")}});TurboDialogBuilder().setTitle("Teknik Destek").setView(c).setNegativeButton("Geri",null).show()}
 private fun sleepMenu(){val times=listOf(0,15,30,60,90,120);TurboDialogBuilder().setTitle("Uyku zamanlayıcısı").setItems(times.map{if(it==0)"Kapalı" else "$it dakika"}.toTypedArray()){_,i->sleepTask?.let{sleepHandler.removeCallbacks(it)};sleepTask=null;if(times[i]>0){val task=Runnable{savePosition();player?.pause();preview?.pause();if(playing)onBackPressed();show("Ana Sayfa")};sleepTask=task;sleepHandler.postDelayed(task,times[i]*60000L)};msg(if(i==0)"Zamanlayıcı kapalı" else "Zamanlayıcı ayarlandı")}.show()}
 private val sleepHandler=android.os.Handler(android.os.Looper.getMainLooper())
 private fun orderKey(page:String)="category_order_"+sessionServer+"_"+sessionUser+"_"+page
 private fun orderedGroups(page:String,groups:List<String>):List<String>{val a=runCatching{JSONArray(prefs.getString(orderKey(page),"[]")?:"[]")}.getOrElse{JSONArray()};return ((0 until a.length()).map{a.optString(it)}.filter{it in groups}+groups).distinct()}
 private fun categoryOrder(page:String){val groups=orderedGroups(page,entries.filter{it.type==page}.map{it.group}.distinct()).toMutableList();val c=column();val list=ListView(this);val adapter=ArrayAdapter<String>(this,android.R.layout.simple_list_item_single_choice,groups.map{groupName(page,it)}.toMutableList());list.adapter=adapter;list.choiceMode=ListView.CHOICE_MODE_SINGLE;c.addView(list,LinearLayout.LayoutParams(-1,dp(260)));var selected=0;list.setItemChecked(0,true);list.setOnItemClickListener{_,_,i,_->selected=i};fun move(delta:Int){val to=selected+delta;if(selected !in groups.indices||to !in groups.indices)return;java.util.Collections.swap(groups,selected,to);selected=to;adapter.clear();adapter.addAll(groups.map{groupName(page,it)});list.setItemChecked(to,true);list.setSelection(to)};add(c,button("↑ Yukarı"){move(-1)});add(c,button("↓ Aşağı"){move(1)});TurboDialogBuilder().setTitle("Kategori sıralaması").setView(c).setPositiveButton("Kaydet"){_,_->prefs.edit().putString(orderKey(page),JSONArray(groups).toString()).apply()}.setNegativeButton("İptal",null).show()}
 private var guideButton:View?=null
 private var guideSequence=0
 private fun showGuide(){val v=guideButton?:return;val token=++guideSequence;v.visibility=View.VISIBLE;v.postDelayed({if(token==guideSequence)v.visibility=View.GONE},3000)}
 private fun loadPreviewEpg(e:Entry,done:(String,Int?)->Unit){val url=api("get_short_epg")+"&stream_id="+enc(e.id)+"&limit=2";Thread{val result=runCatching{val a=JSONObject(get(url)).optJSONArray("epg_listings")?:JSONArray();if(a.length()==0) "Yayın akışı bilgisi bulunamadı" to null else {fun name(o:JSONObject):String{val raw=o.optString("title");return runCatching{String(android.util.Base64.decode(raw,android.util.Base64.DEFAULT),Charsets.UTF_8)}.getOrDefault(raw)};val first=a.getJSONObject(0);val next=a.optJSONObject(1);val start=first.optString("start_timestamp").toLongOrNull();val end=first.optString("stop_timestamp").toLongOrNull();val pct=if(start!=null&&end!=null&&end>start)(((System.currentTimeMillis()/1000-start)*100/(end-start)).coerceIn(0,100)).toInt() else null;("YAYIN AKIŞI • EPG\nŞu anda: "+name(first)+"\n"+first.optString("start")+" – "+first.optString("end")+(if(next!=null)"\nSıradaki: "+name(next)+"\n"+next.optString("start") else "")) to pct}}.getOrElse{"Yayın akışı alınamadı" to null};runOnUiThread{if(!isDestroyed)done(result.first,result.second)}}.start()}
 private fun epg(e:Entry){val c=column();val t=label("Yayın akışı yükleniyor...",16f);add(c,t);val d=TurboDialogBuilder().setTitle(e.name+" • EPG").setView(c).setNegativeButton("Geri",null).create();d.show();Thread{val result=runCatching{val a=JSONObject(get(api("get_short_epg")+"&stream_id="+enc(e.id)+"&limit=2")).optJSONArray("epg_listings")?:JSONArray();(0 until a.length()).map{val o=a.getJSONObject(it);val raw=o.optString("title");val title=runCatching{String(android.util.Base64.decode(raw,android.util.Base64.DEFAULT),Charsets.UTF_8)}.getOrDefault(raw);o.optString("start")+" – "+o.optString("end")+"\n"+title}.joinToString("\n\n").ifBlank{"Yayın akışı bulunamadı"}}.getOrDefault("Yayın akışı alınamadı");runOnUiThread{if(d.isShowing)t.text=result}}.start()}
 private fun offerNext(p:ExoPlayer){val action=nextEpisode?:return;nextEpisode=null;val c=column();val t=label("Sonraki bölüm 10 saniye içinde açılacak");add(c,t);val d=TurboDialogBuilder().setTitle("Sonraki bölüm").setView(c).setPositiveButton("Şimdi oynat"){_,_->action()}.setNegativeButton("İptal",null).create();nextDialog=d;d.show();val deadline=android.os.SystemClock.uptimeMillis()+10000;fun tick(){if(!d.isShowing||player!==p||!foreground){d.dismiss();return};val left=deadline-android.os.SystemClock.uptimeMillis();if(left<=0){d.dismiss();action()}else{t.text="Sonraki bölüm: ${(left+999)/1000} saniye";t.postDelayed({tick()},250)}};tick()}
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun brand()=ImageView(this).apply{setImageResource(R.drawable.home_brand);scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="TURBO IPTV player"}
 private fun backdrop()=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0xff18060d.toInt(),0xff03070d.toInt(),0xff081b30.toInt()))
 private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
 private fun label(s:String,size:Float=18f)=TextView(this).apply { text=tr(s);textSize=size;setTextColor(Color.WHITE);setPadding(dp(8),dp(8),dp(8),dp(8)) }
 private fun button(s:String,action:()->Unit)=Button(this).apply { text=tr(s);isAllCaps=false;setTextColor(Color.WHITE);isFocusable=true;setPadding(dp(12),dp(5),dp(12),dp(5)); val states=android.graphics.drawable.StateListDrawable(); for(state in arrayOf(intArrayOf(android.R.attr.state_focused),intArrayOf())) { states.addState(state,GradientDrawable().apply { setColor(if(state.isNotEmpty()) 0xff701522.toInt() else 0xff101a28.toInt());setStroke(dp(if(state.isNotEmpty())2 else 1),if(state.isNotEmpty())0xffff3445.toInt() else 0xff438dff.toInt());cornerRadius=dp(10).toFloat() }) };background=states;setOnClickListener { action() } }
 private fun add(parent:LinearLayout,v:View){parent.addView(v,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(5) })}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);
    if(savedInstanceState!=null){startHome();
    return};
    loadingScreen();runCatching{intro=android.media.MediaPlayer.create(this,R.raw.thunder_intro);intro?.setOnCompletionListener{stopIntro()};intro?.start()};android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({if(!isFinishing&&!isDestroyed)startHome()},1800)}
 private fun startHome(){if(prefs.getString("mode","")=="xtream"){sessionServer=prefs.getString("server","")!!;sessionUser=prefs.getString("user","")!!;sessionPass=prefs.getString("pass","")!!;remember=true;if(sessionServer.isNotBlank()&&sessionUser.isNotBlank()&&sessionPass.isNotBlank()){refresh();return}};login()}
 private fun login(fromSettings:Boolean=false){loadingBar=null;loadingText=null;generation++;if(!fromSettings){authenticated=false;accountInfo=null};tab=if(fromSettings)"Profiller" else "Giriş";val root=ScrollView(this).apply{setBackgroundColor(Color.rgb(12,16,25))};body=column().apply{setPadding(dp(24),dp(12),dp(24),dp(12))};root.addView(body,android.widget.FrameLayout.LayoutParams((resources.displayMetrics.widthPixels*0.65).toInt(),-2,android.view.Gravity.CENTER_HORIZONTAL));root.background=backdrop();setContentView(root);body.addView(brand(),LinearLayout.LayoutParams(-1,dp(140)));loginStatus=label("HESAP GİRİŞİ",24f).apply{gravity=17;typeface=Typeface.DEFAULT_BOLD};add(body,loginStatus!!);profile()}

 private fun show(page:String){ livePreviewEntry=null; stopPreview(); if(!authenticated){login();return}; savePosition();retryHandler.removeCallbacks(positionTick);nextDialog?.dismiss();nextEpisode=null;player?.release();player=null;playing=false;overlay=null;tab=page
 if(page in listOf("Canlı TV","Film","Dizi")){browse(page);return}
 if(page=="Profiller"){login(true);return}
 if(page=="Ayarlar"){body=column().apply{background=backdrop();setPadding(dp(32),dp(8),dp(32),dp(8))};setContentView(body);val top=LinearLayout(this);top.addView(label("AYARLAR",28f).apply{gravity=17;typeface=Typeface.DEFAULT_BOLD},LinearLayout.LayoutParams(0,-2,1f));add(body,top);settings();return}
 if(page=="Ana Sayfa"){body=column().apply{setBackgroundColor(Color.rgb(12,16,25));setPadding(dp(16),dp(8),dp(16),dp(8))};setContentView(body);dashboard();return}
 val root=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;setBackgroundColor(Color.rgb(12,16,25));setPadding(dp(10),dp(10),dp(10),dp(10)) };setContentView(root)
 menu=column().apply { setBackgroundColor(Color.rgb(28,36,50));setPadding(dp(8),dp(8),dp(8),dp(8)) };root.addView(menu,LinearLayout.LayoutParams(dp(155),-1));add(menu,label("⚡ TURBO IPTV",22f).apply { setTextColor(red);setTypeface(null,Typeface.BOLD) })
 val ms=ScrollView(this);val mc=column();ms.addView(mc);menu.addView(ms,LinearLayout.LayoutParams(-1,0,1f));for(p in listOf("Ana Sayfa")){add(mc,button((if(p==page) "● " else "")+p){if(p=="Yenile") refresh() else show(p)})}
 body=column().apply { setPadding(dp(12),0,dp(4),0) };
    root.addView(body,LinearLayout.LayoutParams(0,-1,1f));
    add(body,label(page,26f));
    when(page){"Profiller"->profile();"Ayarlar"->settings();"Ara"->{val q=field("Kanal, film veya dizi","");
    add(body,q);
    add(body,button("Ara"){render(entries.filter{it.name.contains(q.text.toString(),true)})})};"Ana Sayfa"->{add(body,label("Televizyon keyfini keşfet"));
    for(t in listOf("Canlı TV","Film","Dizi"))add(body,button("$t  •  ${entries.count{it.type==t}}") {show(t)});
    if(entries.isEmpty())add(body,button("IPTV profili ekle"){show("Profiller")})};"Favoriler"->render(entries.filter{prefs.getStringSet("favorites",emptySet())!!.contains(it.name)});"Son İzlenenler"->render(entries.filter{prefs.getStringSet("recent",emptySet())!!.contains(it.name)});
    else->render(entries.filter{it.type==page})};
    mc.getChildAt(0)?.requestFocus() }
 private fun field(h:String,v:String,secret:Boolean=false)=EditText(this).apply {hint=tr(h);setText(v);setSingleLine(true);inputType=if(secret)129 else 1;setTextColor(Color.WHITE);setHintTextColor(Color.LTGRAY);background=panel();setPadding(dp(14),dp(8),dp(14),dp(8));setOnFocusChangeListener{v,f->v.background=panel(f)}}
 private fun profile(){val c=column();
    add(body,c);
    val modes=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL};
    val code=RadioButton(this).apply{id=View.generateViewId();
    text="Sunucu Kodu";
    setTextColor(Color.WHITE)};
    val url=RadioButton(this).apply{id=View.generateViewId();
    text="Sunucu URL";
    setTextColor(Color.WHITE)};
    modes.addView(url);
    modes.addView(code);
    add(c,modes);
    val server=field("Sunucu URL adresinizi giriniz","");
    val user=field("Kullanıcı adı","");
    val pass=field("Şifre","",true);
    val keep=CheckBox(this).apply{text="Beni hatırla";
    setTextColor(Color.WHITE);
    isChecked=true};
    modes.setOnCheckedChangeListener{_,id->server.setText("");
    server.hint=if(id==code.id)"Sunucu kodunuzu girin" else "Sunucu URL adresinizi giriniz"};
    modes.check(if(loginDraft&&draftCode)code.id else url.id);
    if(loginDraft){server.setText(draftRaw);user.setText(sessionUser);pass.setText(sessionPass);keep.isChecked=remember}
    add(c,server);add(c,user)
    val passRow=LinearLayout(this).apply{background=panel();gravity=17};pass.background=null;pass.setOnFocusChangeListener{_,f->passRow.background=panel(f)};passRow.addView(pass,LinearLayout.LayoutParams(0,-2,1f));val eye=button("👁"){val pos=pass.selectionStart;pass.transformationMethod=if(pass.transformationMethod is android.text.method.PasswordTransformationMethod)null else android.text.method.PasswordTransformationMethod.getInstance();pass.setSelection(pos.coerceIn(0,pass.length()))};passRow.addView(eye,LinearLayout.LayoutParams(dp(60),-2));add(c,passRow);add(c,keep)
    val enter=button("GİRİŞ YAP"){val raw=server.text.toString().trim().trimEnd('/');
    val address=if(modes.checkedRadioButtonId==code.id)serverCodes[raw] else if(valid(raw))raw else "http://$raw";
    if(address==null){msg("Geçersiz sunucu kodu");
    return@button};
    if(!valid(address)||runCatching{java.net.URI.create(address).host}.getOrNull().isNullOrBlank()||user.text.isBlank()||pass.text.isBlank()){msg("Giriş bilgilerini kontrol edin");
    return@button};
    sessionServer=address;
    sessionUser=user.text.toString();
    sessionPass=pass.text.toString();
    remember=keep.isChecked;loginDraft=true;draftRaw=raw;draftCode=modes.checkedRadioButtonId==code.id
    refresh()};add(c,enter)
    for((from,to) in listOf(server to user,user to pass,pass to enter)){from.imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_NEXT;from.setOnEditorActionListener{_,action,event->if(action==android.view.inputmethod.EditorInfo.IME_ACTION_NEXT||action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE||(event?.keyCode==android.view.KeyEvent.KEYCODE_ENTER&&event.action==android.view.KeyEvent.ACTION_DOWN)){to.requestFocus();if(from===pass)(getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(pass.windowToken,0);true}else false}}

    if(authenticated)add(c,button("Çıkış yap"){logout()}) else add(c,button("ÇIKIŞ"){finish()})}
 private fun logout(){loginDraft=false;draftRaw="";prefs.edit().remove("mode").remove("server").remove("user").remove("pass").remove("m3u").apply();sessionServer="";sessionUser="";sessionPass="";entries.clear();login()}
 private fun choose(title:String,key:String,options:Array<String>,values:Array<String> = options){val selected=values.indexOf(prefs.getString(key,values[0])).coerceAtLeast(0);TurboDialogBuilder().setTitle(title).setSingleChoiceItems(options,selected){d,i->prefs.edit().putString(key,values[i]).apply();d.dismiss();show("Ayarlar");if(key=="format"&&authenticated)refresh()}.setNegativeButton("İptal",null).show()}
 private fun tr(value:String):String{val i=listOf("Türkçe","English","Deutsch","Français").indexOf(prefs.getString("language","Türkçe"));if(i<=0)return value;var out=value;for(row in arrayOf(arrayOf("Sunucu değiştir / Yeni hesap ekle","Change server / Add account","Server wechseln / Konto hinzufügen","Changer de serveur / Ajouter un compte"),
arrayOf("En az 3 karakter yazınız","Enter at least 3 characters","Mindestens 3 Zeichen","Au moins 3 caractères"),
arrayOf("Film ve dizi oynatıcısı","Movie and series player","Film- und Serienplayer","Lecteur films et séries"),
arrayOf("Son İzlenenler","Recently watched","Zuletzt angesehen","Vu récemment"),
arrayOf("İzleme geçmişini sil","Clear history","Verlauf löschen","Effacer historique"),
arrayOf("Canlı TV oynatıcısı","Live TV player","Live-TV-Player","Lecteur TV en direct"),
arrayOf("Hız Testi Başlat","Start speed test","Speedtest starten","Lancer le test"),
arrayOf("Dahili oynatıcı","Internal player","Interner Player","Lecteur interne"),
arrayOf("Ebeveyn kilidi","Parental lock","Kindersicherung","Contrôle parental"),
arrayOf("Yayın formatı","Stream format","Streamformat","Format du flux"),
arrayOf("Profil Girişi","Profile login","Profilanmeldung","Connexion au profil"),
arrayOf("Liste güncel","List updated","Liste aktuell","Liste à jour"),
arrayOf("Ana Sayfa","Home","Startseite","Accueil"),
arrayOf("Hesabınız","Your account","Ihr Konto","Votre compte"),
arrayOf("Çıkış yap","Log out","Abmelden","Déconnexion"),
arrayOf("Kullanıcı","User","Benutzer","Utilisateur"),
arrayOf("CANLI TV","LIVE TV","LIVE-TV","TV EN DIRECT"),
arrayOf("Canlı TV","Live TV","Live-TV","TV en direct"),
arrayOf("FİLMLER","MOVIES","FILME","FILMS"),
arrayOf("DİZİLER","SERIES","SERIEN","SÉRIES"),
arrayOf("AYARLAR","SETTINGS","EINSTELLUNGEN","PARAMÈTRES"),
arrayOf("Bitiş","Expiry","Ablauf","Expiration"),
arrayOf("Kalan","Remaining","Verbleibend","Restant"),
arrayOf("TAMAM","OK","OK","OK"),
arrayOf("Film","Movie","Film","Film"),
arrayOf("Dizi","Series","Serie","Série"),
arrayOf(" gün"," days"," Tage"," jours"),
arrayOf("Dil","Language","Sprache","Langue"))){out=out.replace(row[0],row[i])};return out}
 private fun speedTest():String{val base="https://speed.cloudflare.com";fun measure(size:Int,upload:Boolean):Double{val c=URL(base+if(upload)"/__up" else "/__down?bytes=$size").openConnection() as java.net.HttpURLConnection;c.connectTimeout=10000;c.readTimeout=15000;c.useCaches=false;c.setRequestProperty("User-Agent","TURBO IPTV/2.0");try{val t=System.nanoTime();var n=0L;if(upload){c.requestMethod="POST";c.doOutput=true;c.setFixedLengthStreamingMode(size);c.outputStream.use{it.write(ByteArray(size))};c.inputStream.use{it.readBytes()};n=size.toLong()}else{c.inputStream.use{val b=ByteArray(65536);while(true){val k=it.read(b);if(k<0)break;n+=k}}};return n*8000.0/(System.nanoTime()-t).coerceAtLeast(1L)}finally{c.disconnect()}};val t=System.nanoTime();val c=URL(base+"/__down?bytes=1").openConnection() as java.net.HttpURLConnection;c.connectTimeout=10000;c.readTimeout=10000;try{c.inputStream.close()}finally{c.disconnect()};val ping=(System.nanoTime()-t)/1000000;val down=measure(10000000,false);val up=measure(3000000,true);return String.format(java.util.Locale.US,"↓ %.1f Mbps   ↑ %.1f Mbps   HTTP %d ms",down,up,ping)}
 private fun settings(){val scroll=ScrollView(this);
    val c=column();
    scroll.addView(c);
    body.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));
    val speed=LinearLayout(this).apply{gravity=17;background=panel()};val result=label("↓ — Mbps   ↑ — Mbps   Ping — ms",12f).apply{setSingleLine(true);if(android.os.Build.VERSION.SDK_INT>=26)setAutoSizeTextTypeUniformWithConfiguration(8,12,1,android.util.TypedValue.COMPLEX_UNIT_SP)};speed.addView(result,LinearLayout.LayoutParams(0,-2,1f));speed.addView(label("TURBO SPEED TEST",23f).apply{gravity=17;setSingleLine(true);typeface=Typeface.DEFAULT_BOLD;setTextColor(0xffffd044.toInt());if(android.os.Build.VERSION.SDK_INT>=26)setAutoSizeTextTypeUniformWithConfiguration(10,23,1,android.util.TypedValue.COMPLEX_UNIT_SP)},LinearLayout.LayoutParams(0,-2,1f));val start=button("Hız Testi Başlat"){result.text="Ölçülüyor...";Thread{val value=runCatching{speedTest()}.getOrElse{"Test başarısız: "+(it.message?:"Bağlantı hatası").take(60)};runOnUiThread{if(result.isAttachedToWindow)result.text=value}}.start()};start.background=android.graphics.drawable.StateListDrawable().apply{for(f in listOf(true,false))addState(if(f)intArrayOf(android.R.attr.state_focused) else intArrayOf(),GradientDrawable().apply{setColor(if(f)0xfff03750.toInt() else 0xffc51b32.toInt());cornerRadius=dp(8).toFloat();setStroke(dp(if(f)3 else 1),0xffffb0b8.toInt())})};speed.addView(start);add(c,speed)
    add(c,button("Hesabınız"){account()});add(c,button("Kategori sıralaması"){val pages=arrayOf("Canlı TV","Film","Dizi");TurboDialogBuilder().setTitle("Kategori sıralaması").setItems(pages){_,i->categoryOrder(pages[i])}.show()});
    add(c,button("Sunucu değiştir / Yeni hesap ekle"){show("Profiller")});
    add(c,button("Ebeveyn kilidi"){parental()});
    add(c,button("Dil: "+prefs.getString("language","Türkçe")){choose("Dil","language",arrayOf("Türkçe","English","Deutsch","Français"))});
    add(c,button("Film ve dizi oynatıcısı: "+prefs.getString("vodPlayer","Dahili oynatıcı")){choose("Film ve dizi oynatıcısı","vodPlayer",arrayOf("Dahili oynatıcı","VLC"))});
    add(c,button("Yayın formatı: "+prefs.getString("format","ts")){choose("Yayın formatı","format",arrayOf("MPEG-TS","HLS"),arrayOf("ts","m3u8"))});
    add(c,button("Canlı TV oynatıcısı: "+prefs.getString("livePlayer","Dahili oynatıcı")){choose("Canlı TV oynatıcısı","livePlayer",arrayOf("Dahili oynatıcı","VLC"))});
    add(c,button("Çıkış yap"){logout()});
    add(c,button("Sistem Durumu"){systemStatus()});add(c,button("Teknik Destek"){support()});add(c,button("Uyku zamanlayıcısı"){sleepMenu()});
    add(c,button("İzleme geçmişini sil"){TurboDialogBuilder().setTitle("İzleme geçmişi silinsin mi?").setPositiveButton("Sil"){_,_->prefs.edit().remove("recent").remove(historyKey("Film")).remove(historyKey("Dizi")).remove(historyKey("Canlı TV")).apply();
    msg("Geçmiş silindi")}.setNegativeButton("İptal",null).show()});
    }
 private fun account(){if(sessionServer.isBlank()){msg("Xtream hesabı kayıtlı değil");
    show("Profiller");
    return};
    val token=generation;
    msg("Hesap bilgileri alınıyor");
    Thread{try{val o=JSONObject(get(api(""))).getJSONObject("user_info");
    val expiry=o.optString("exp_date").toLongOrNull()?.let{java.text.SimpleDateFormat("dd.MM.yyyy",java.util.Locale.getDefault()).format(java.util.Date(it*1000))}?:"Belirtilmemiş";
    val info=listOf("Sunucu: "+sessionServer,"Kullanıcı: "+sessionUser,"Durum: "+o.optString("status","Bilinmiyor"),"Bitiş: "+expiry,"Aktif bağlantı: "+o.optString("active_cons","?"),"Maksimum bağlantı: "+o.optString("max_connections","?")).joinToString("\n");
    runOnUiThread{if(!isDestroyed&&token==generation)TurboDialogBuilder().setTitle("Hesabınız").setMessage(info).setPositiveButton("Tamam",null).show()}}catch(e:Exception){runOnUiThread{if(!isDestroyed)msg("Hesap bilgileri alınamadı")}}}.start()}
 private fun valid(s:String)=s.startsWith("http://",true)||s.startsWith("https://",true)
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 private fun get(s:String,onBytes:((Long,Long)->Unit)?=null):String {val c=URL(s).openConnection() as java.net.HttpURLConnection;try{c.connectTimeout=15000;c.readTimeout=45000;c.instanceFollowRedirects=true;c.setRequestProperty("User-Agent","Mozilla/5.0 TURBO IPTV/1.9");c.setRequestProperty("Accept","*/*");val code=c.responseCode;if(code !in 200..299)throw IllegalStateException("HTTP $code");return c.inputStream.use{input->val out=java.io.ByteArrayOutputStream();val buf=ByteArray(16384);val total=c.contentLength.toLong();var count=0L;var last=0L;while(true){val n=input.read(buf);if(n<0)break;out.write(buf,0,n);count+=n;val now=android.os.SystemClock.elapsedRealtime();if(now-last>=200){onBytes?.invoke(count,total);last=now}};out.toString("UTF-8")}.trimStart('\uFEFF')}finally{c.disconnect()}}
 private fun error(e:Exception):String=when(e){is java.net.UnknownHostException->"Sunucu adresi bulunamadı";is java.net.SocketTimeoutException->"Sunucu zaman aşımı";is java.net.ConnectException->"Sunucuya bağlantı kurulamadı";is javax.net.ssl.SSLException->"SSL bağlantı hatası";is org.json.JSONException->"Sunucu beklenen JSON verisini göndermedi";is IllegalStateException->e.message?.takeIf{it.startsWith("HTTP ")||it=="Hesap doğrulanamadı"||it=="İçerik bulunamadı"}?:"Sunucu yanıtı geçersiz";else->"Bağlantı hatası"}
 private fun api(action:String):String {val s=sessionServer;val u=enc(sessionUser);val p=enc(sessionPass);return "$s/player_api.php?username=$u&password=$p"+(if(action.isBlank()) "" else "&action=$action")}
 private fun stream(kind:String,id:String,ext:String):String {val s=sessionServer;val u=enc(sessionUser);val p=enc(sessionPass);return "$s/$kind/$u/$p/$id.$ext"}
 private fun refresh(){val mode="xtream";
    if(sessionServer.isBlank()){show("Profiller");
    return};
    val token=++generation;
    if(tab=="Giriş"||tab=="Profiller") {val status=label("",12f);val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;progressTintList=android.content.res.ColorStateList.valueOf(0xffff304c.toInt())};add(body,status);body.addView(bar,LinearLayout.LayoutParams(-1,dp(5)));loadingText=status;loadingBar=bar}else loadingScreen();
    progress(token,0,"Hesap doğrulanıyor");
    Thread{try{var loadedInfo:JSONObject?=null;
    val result=mutableListOf<Entry>();
    val warnings=mutableListOf<String>();
    val names=mutableMapOf<String,String>();
    if(mode=="m3u"){var name="Kanal";
    var group="";
    get(prefs.getString("m3u","")!!).lineSequence().forEach{raw->val l=raw.trim();
    if(l.startsWith("#EXTINF")){name=l.substringAfterLast(',');
    group=Regex("group-title=\"([^\"]*)\"").find(l)?.groupValues?.get(1)?:""}else if(valid(l)){val type=when{l.contains("/movie/")->"Film";
    l.contains("/series/")->"Dizi";
    else->"Canlı TV"};
    result.add(Entry(name,l,type,group));
    name="Kanal";
    group=""}}}else{val info=JSONObject(get(api(""))).optJSONObject("user_info")?:throw IllegalStateException("Hesap doğrulanamadı");
    if(info.optString("auth")!="1"&&info.optString("auth")!="true")throw IllegalStateException("Hesap doğrulanamadı");
    loadedInfo=info;
    progress(token,20,"Canlı TV yükleniyor");
    for((kind,action,type) in listOf(Triple("live","get_live_streams","Canlı TV"),Triple("movie","get_vod_streams","Film"),Triple("series","get_series","Dizi"))){try{val cats=JSONArray(get(api(when(kind){"live"->"get_live_categories";"movie"->"get_vod_categories";
    else->"get_series_categories"})));
    for(j in 0 until cats.length()){val c=cats.getJSONObject(j);
    names[type+":"+c.optString("category_id")]=c.optString("category_name")}}catch(_:Exception){};
    try{val start=when(kind){"live"->20;"movie"->40;else->75};val end=when(kind){"live"->39;"movie"->74;else->98};val stage=when(kind){"live"->"Kanallar yükleniyor";"movie"->"Filmler yükleniyor";else->"Diziler yükleniyor"};val a=JSONArray(get(api(action)){done,total->if(total>0)progress(token,start+((end-start)*done.toDouble()/total).toInt().coerceIn(0,end-start),stage)});
    for(i in 0 until a.length()){val o=a.getJSONObject(i);
    val id=o.optString(if(kind=="series")"series_id" else "stream_id");
    if(id.isBlank())continue;
    result.add(Entry(o.optString("name"),if(kind=="series")"" else stream(kind,id,if(kind=="live")prefs.getString("format","ts")!! else o.optString("container_extension","mp4")),type,o.optString("category_id"),if(kind=="series")id else "",o.optString(if(kind=="series")"cover" else "stream_icon"),id))}}catch(e:Exception){warnings.add("$type: ${error(e)}")};
    progress(token,when(kind){"live"->40;"movie"->75;
    else->99},when(kind){"live"->"Filmler yükleniyor";"movie"->"Diziler yükleniyor";
    else->"Listeler hazırlanıyor"})}};
    progress(token,100,if(warnings.isEmpty())"Yükleme tamamlandı" else "Yükleme tamamlandı (eksik listeler)");
    Thread.sleep(350);
    runOnUiThread{if(token==generation&&!isDestroyed){entries.clear();
    entries.addAll(result);
    categoryNames.clear();
    categoryNames.putAll(names);
    accountInfo=loadedInfo;
    listsCurrent=warnings.isEmpty();
    authenticated=true;loginDraft=false;
    val edit=prefs.edit();
    if(remember)edit.putString("mode","xtream").putString("server",sessionServer).putString("user",sessionUser).putString("pass",sessionPass) else edit.remove("mode").remove("server").remove("user").remove("pass");
    edit.apply();
    loginStatus=null;
    loadingBar=null;
    loadingText=null;
    show("Ana Sayfa");
    subscriptionWarning();
    msg("${result.size} içerik yüklendi"+if(warnings.isEmpty()) "" else " • "+warnings.joinToString("; "))}}}catch(e:Exception){runOnUiThread{if(token==generation&&!isDestroyed){val detail=if(e is java.io.IOException) "Sunucuya bağlantı kurulamadı. Tekrar deneyiniz." else "Kullanıcı adınız veya şifreniz hatalı."
    if(!loginDraft){loginDraft=true;draftRaw=sessionServer;draftCode=false};login();val c=column().apply{background=panel();setPadding(dp(24),dp(16),dp(24),dp(16))};add(c,label("GİRİŞ BAŞARISIZ",26f).apply{gravity=17;setTextColor(0xffff3445.toInt());typeface=Typeface.DEFAULT_BOLD});add(c,label(detail).apply{gravity=17});val d=android.app.Dialog(this);add(c,button("TEKRAR DENE"){d.dismiss()});d.setContentView(c);d.show();d.window?.setBackgroundDrawableResource(android.R.color.transparent);d.window?.setLayout(dp(420),-2)}}}}.start()}
 private fun artwork(url:String,poster:Boolean):ImageView=ImageView(this).apply{scaleType=if(poster)ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER;
    setBackgroundColor(0xff263448.toInt());
    setImageResource(if(poster)android.R.drawable.ic_media_play else android.R.drawable.ic_menu_slideshow);
    if(valid(url)){val cached=images.get(url);
    if(cached!=null)setImageBitmap(cached) else {val target=this;
    imagePool.execute{try{val c=URL(url).openConnection();
    c.connectTimeout=6000;
    c.readTimeout=8000;
    val b=c.getInputStream().use{android.graphics.BitmapFactory.decodeStream(it)};
    if(b!=null){val scaled=android.graphics.Bitmap.createScaledBitmap(b,minOf(b.width,320),minOf(b.height,480),true);
    images.put(url,scaled);
    runOnUiThread{if(!isDestroyed)target.setImageBitmap(scaled)}}}catch(_:Exception){}}}}}
 private fun groupName(type:String,group:String)=categoryNames["$type:$group"]?:group.ifBlank{"Diğer"}
 private fun lockKey(type:String,group:String)="$type:$group"
 private fun locked(type:String,group:String):Boolean{
    val key=lockKey(type,group)
    val name=groupName(type,group)
    val adult=Regex("(?i)xxx|\\+18|18\\+|adult|yetişkin").containsMatchIn(name)
    return key in prefs.getStringSet("lockedGroups",emptySet())!! || (adult && key !in prefs.getStringSet("allowedGroups",emptySet())!!)
 }
 private fun pin(action:()->Unit){val input=field("4 haneli PIN","",true).apply{inputType=18;filters=arrayOf(android.text.InputFilter.LengthFilter(4))};TurboDialogBuilder().setTitle("Ebeveyn PIN").setView(input).setPositiveButton("Tamam"){_,_->if(input.text.toString()==prefs.getString("parentPin","0000"))action() else msg("Yanlış PIN")}.setNegativeButton("İptal",null).show()}
 private fun parental(){pin{val types=arrayOf("Canlı TV","Film","Dizi","PIN değiştir");TurboDialogBuilder().setTitle("Ebeveyn kilidi").setItems(types){_,i->if(i==3){val input=field("Yeni 4 haneli PIN","",true).apply{inputType=18;filters=arrayOf(android.text.InputFilter.LengthFilter(4))};TurboDialogBuilder().setTitle("PIN değiştir").setView(input).setPositiveButton("Kaydet"){_,_->val v=input.text.toString();if(v.matches(Regex("[0-9]{4}")))prefs.edit().putString("parentPin",v).apply() else msg("4 rakam girin")}.setNegativeButton("İptal",null).show()}else{val type=types[i];val groups=entries.filter{it.type==type}.map{it.group}.distinct();val checked=groups.map{locked(type,it)}.toBooleanArray();TurboDialogBuilder().setTitle(type).setMultiChoiceItems(groups.map{groupName(type,it)}.toTypedArray(),checked){_,j,v->checked[j]=v}.setPositiveButton("Kaydet"){_,_->val locks=prefs.getStringSet("lockedGroups",emptySet())!!.toMutableSet();val allowed=prefs.getStringSet("allowedGroups",emptySet())!!.toMutableSet();groups.forEachIndexed{j,g->val k=lockKey(type,g);if(checked[j]){locks.add(k);allowed.remove(k)}else{locks.remove(k);allowed.add(k)}};prefs.edit().putStringSet("lockedGroups",locks).putStringSet("allowedGroups",allowed).apply()}.setNegativeButton("İptal",null).show()}}.show()}}
 private fun categoryIcon(name:String):String{val n=name.lowercase();return when{ "netflix" in n->"N";"amazon" in n||"prime" in n->"▶";"disney" in n->"✦";"spor" in n->"⚽";"komedi" in n->"☺";"korku" in n->"☾";"belgesel" in n->"◎";"aksiyon" in n->"⚡";else->"▣"}}
 private fun browse(page:String){val root=LinearLayout(this).apply{background=backdrop();setPadding(dp(8),dp(8),dp(8),dp(8))};setContentView(root)
    val side=column();root.addView(side,LinearLayout.LayoutParams(if(mobile()) (resources.displayMetrics.widthPixels*.48f).toInt() else dp(190),-1));add(side,label(page,22f))
    val all=entries.filter{it.type==page};val keys=listOf<String?>(null)+listOf(recentGroup,"__favorites__")+orderedGroups(page,all.map{it.group}.distinct());val cats=ListView(this);categoryView=cats;side.addView(cats,LinearLayout.LayoutParams(-1,0,1f));cats.adapter=object:ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,keys.map{g->if(g==null)tr("Tümü") else if(g==recentGroup)tr("Son İzlenenler") else if(g=="__favorites__") "Favoriler" else (if(locked(page,g))"🔒" else "")+"  "+groupName(page,g).replace(Regex("^TR\\|(?:DİZİ|FILM|FİLM)\\s*[►>]+\\s*",RegexOption.IGNORE_CASE),"").trim()}){override fun getView(position:Int,convertView:View?,parent:ViewGroup):View{return (super.getView(position,convertView,parent) as TextView).apply{if(mobile()){setSingleLine(true);ellipsize=android.text.TextUtils.TruncateAt.MARQUEE;isSelected=true;textSize=14f}}}}
    if(mobile()){val handle=View(this).apply{setBackgroundColor(0xff438dff.toInt());contentDescription="Kategori genişliği"};root.addView(handle,LinearLayout.LayoutParams(dp(12),-1));var start=0f;var width=0;handle.setOnTouchListener{_,event->when(event.actionMasked){android.view.MotionEvent.ACTION_DOWN->{start=event.rawX;width=side.width;true};android.view.MotionEvent.ACTION_MOVE->{side.layoutParams=side.layoutParams.apply{this.width=(width+event.rawX-start).toInt().coerceIn(dp(100),maxOf(dp(100),(root.width*.78f).toInt()))};true};else->true}}}
    body=column();root.addView(body,LinearLayout.LayoutParams(0,-1,1f));val header=LinearLayout(this);header.addView(View(this),LinearLayout.LayoutParams(0,1,1f));val q=field(when(page){"Film"->"Filmlerde ara...";"Dizi"->"Dizilerde ara...";else->"Kanallarda ara..."},"");header.addView(q,LinearLayout.LayoutParams(if(mobile())-1 else dp(230),-2));add(body,header)
    activeGroup=null
    val handler=android.os.Handler(android.os.Looper.getMainLooper())
    var request=0
    var pending:Runnable?=null
    val unlocked=keys.filterNotNull().filter{it!=recentGroup&&it!="__favorites__"}.filterNot{locked(page,it)}.toHashSet()
    fun update(delay:Long=0){
        pending?.let{handler.removeCallbacks(it)}
        val token=++request
        val group=activeGroup
        val query=q.text.toString().trim().let{if(it.length>=3)it else ""}
        val order=if(group==recentGroup)history(page) else emptyList()
        val task=Runnable{
            searchPool.execute{
                val result=if(group=="__favorites__") all.filter{it.group in unlocked&&prefs.getStringSet("favorites",emptySet())!!.contains(it.name)&&it.name.contains(query,true)} else if(group==recentGroup){val byKey=all.filter{it.group in unlocked&&it.name.contains(query,true)}.associateBy{entryKey(it)};order.mapNotNull{byKey[it]}}else all.filter{(if(group==null)it.group in unlocked else it.group==group)&&it.name.contains(query,true)}
                runOnUiThread{if(!isDestroyed&&root.isAttachedToWindow&&tab==page&&token==request)render(result)}
            }
        }
        pending=task;handler.postDelayed(task,delay)
    }
    cats.setOnItemClickListener{_,_,pos,_->val g=keys[pos];if(g!=null&&g!=recentGroup&&g!="__favorites__"&&locked(page,g))pin{activeGroup=g;update()}else{activeGroup=g;update()}}
    q.hint="En az 3 karakter yazınız"
    var wasSearching=false
    q.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){val searching=(s?.toString()?.trim()?.length?:0)>=3;if(searching||wasSearching)update(if(searching)400 else 0);wasSearching=searching};override fun afterTextChanged(s:android.text.Editable?){}})
    refreshRecent={if(activeGroup==recentGroup)update()};update();cats.requestFocus()}
 private fun itemAdapter(items:List<Entry>,poster:Boolean)=object:BaseAdapter(){override fun getCount()=items.size;
    override fun getItem(p:Int)=items[p];
    override fun getItemId(p:Int)=p.toLong();
    override fun getView(p:Int,old:View?,parent:ViewGroup?):View{val e=items[p];
    val row=LinearLayout(this@MainActivity).apply{orientation=if(poster)LinearLayout.VERTICAL else LinearLayout.HORIZONTAL;
    gravity=android.view.Gravity.CENTER_VERTICAL;
    setPadding(dp(5),dp(5),dp(5),dp(5))};
    val img=artwork(e.image,poster);
    row.addView(img,LinearLayout.LayoutParams(if(poster)-1 else dp(52),dp(if(poster)155 else 42)));
    row.addView(label(e.name,if(poster)14f else 17f).apply{maxLines=2},LinearLayout.LayoutParams(if(poster)-1 else 0,-2,if(poster)0f else 1f));
    return row}}
 private fun openEntry(e:Entry){if(e.seriesId.isNotEmpty())episodes(e) else if(e.type=="Film")movieDetails(e) else play(e)}
 private fun metadata(o:JSONObject):String=listOf("Yayın tarihi" to o.optString("releaseDate",o.optString("releasedate")),"Tür" to o.optString("genre"),"Puan" to o.optString("rating"),"Oyuncular" to o.optString("cast"),"Konu" to o.optString("plot")).filter{it.second.isNotBlank()&&it.second!="null"}.joinToString("\n\n"){it.first+": "+it.second}
 private fun detailDialog(c:LinearLayout):android.app.Dialog{val d=android.app.Dialog(this);c.background=dialogPanel();c.setPadding(dp(18),dp(12),dp(18),dp(12));d.setContentView(c);return d}
 private fun detailShow(d:android.app.Dialog){d.show();d.window?.setBackgroundDrawableResource(android.R.color.transparent);d.window?.setLayout((resources.displayMetrics.widthPixels*.82f).toInt(),(resources.displayMetrics.heightPixels*.86f).toInt())}
 private fun detailScroll(v:View)=ScrollView(this).apply{isFocusable=true;isVerticalScrollBarEnabled=true;isScrollbarFadingEnabled=false;addView(v);setOnKeyListener{_,key,event->if(event.action==android.view.KeyEvent.ACTION_DOWN&&key in listOf(android.view.KeyEvent.KEYCODE_DPAD_UP,android.view.KeyEvent.KEYCODE_DPAD_DOWN)){val delta=dp(55)*(if(key==android.view.KeyEvent.KEYCODE_DPAD_DOWN)1 else -1);val before=scrollY;scrollBy(0,delta);scrollY!=before}else false}}
 private fun movieDetails(e:Entry){val c=column();add(c,label(e.name,24f).apply{gravity=17;typeface=Typeface.DEFAULT_BOLD});val row=LinearLayout(this);c.addView(row,LinearLayout.LayoutParams(-1,0,1f));row.addView(artwork(e.image,false),LinearLayout.LayoutParams(0,-1,1f));val info=label(e.name,18f);row.addView(detailScroll(info),LinearLayout.LayoutParams(0,-1,2f));val d=detailDialog(c);val actions=LinearLayout(this);c.addView(actions);val back=button("GERİ"){d.dismiss()};val playButton=button("▶ FİLMİ OYNAT"){d.dismiss();returnPlayback={movieDetails(e)};play(e)};fun colorButton(v:View,color:Int){val states=android.graphics.drawable.StateListDrawable();for(f in listOf(true,false))states.addState(if(f)intArrayOf(android.R.attr.state_focused) else intArrayOf(),GradientDrawable().apply{setColor(color);setStroke(dp(if(f)4 else 1),if(f)Color.WHITE else 0xff559fff.toInt());cornerRadius=dp(9).toFloat()});v.background=states};colorButton(back,0xff123e82.toInt());colorButton(playButton,0xffbd1535.toInt());actions.addView(back,LinearLayout.LayoutParams(0,-2,1f));actions.addView(playButton,LinearLayout.LayoutParams(0,-2,2f));detailShow(d);playButton.requestFocus();if(e.id.isNotBlank())Thread{try{val o=JSONObject(get(api("get_vod_info")+"&vod_id="+enc(e.id))).optJSONObject("info")?:JSONObject();runOnUiThread{if(d.isShowing)info.text=metadata(o).ifBlank{e.name}}}catch(_:Exception){}}.start()}
 private var mobileSelected:Entry?=null
 private var rotationPlayback=false
 override fun onConfigurationChanged(newConfig:android.content.res.Configuration){
    super.onConfigurationChanged(newConfig)
    if(!mobile())return
    if(newConfig.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE && !playing && tab=="Canlı TV"){
      mobileSelected?.let{rotationPlayback=true;play(it);requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED}
    }else if(newConfig.orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT && playing && rotationPlayback){rotationPlayback=false;onBackPressed()}
 }
 private var livePreviewEntry:Entry?=null
 private var mobilePreview:((Int)->Unit)?=null
 private fun render(items:List<Entry>){mobilePreview=null;mobileSelected=null;stopPreview();while(body.childCount>1)body.removeViewAt(1);
    visibleItems=items;
    if(items.isEmpty()){add(body,label("İçerik bulunamadı"));
    return};
    val poster=tab in listOf("Film","Dizi")&&items.any{it.image.isNotBlank()};
    val list:AbsListView=if(poster)GridView(this).apply{numColumns=if(mobile())2 else 4;
    horizontalSpacing=dp(5);
    verticalSpacing=dp(5)} else ListView(this);
    if(tab=="Canlı TV"){
      val split=LinearLayout(this).apply{if(mobile())orientation=LinearLayout.VERTICAL};body.addView(split,LinearLayout.LayoutParams(-1,0,1f));val right=column();if(mobile()){split.addView(right,LinearLayout.LayoutParams(-1,-2));split.addView(list,LinearLayout.LayoutParams(-1,0,1f))}else{split.addView(list,LinearLayout.LayoutParams(0,-1,1f));split.addView(right,LinearLayout.LayoutParams(0,-1,1.35f))};val pv=PlayerView(this).apply{useController=false;isFocusable=false;descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS};right.addView(pv,LinearLayout.LayoutParams(-1,(resources.displayMetrics.widthPixels*.39f*9/16).toInt()));val title=label("",20f);add(right,title);add(right,label("OK — Kanal seç / Tam ekran",14f));var seq=0
      val info=label("",14f);val progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;progressTintList=android.content.res.ColorStateList.valueOf(0xffff304b.toInt());visibility=View.GONE};add(right,info);right.addView(progress,LinearLayout.LayoutParams(-1,dp(5)))
      var selected:Entry?=null
      fun select(e:Entry, explicit:Boolean){
        if(explicit && selected?.url==e.url && preview!=null && !mobile()){play(e);return}
        selected=e;livePreviewEntry=e;mobileSelected=e;title.text=e.name;rememberEntry(e);val token=++seq
        stopPreview();preview=ExoPlayer.Builder(this).build().also{pv.player=it;installRetry(it,true);it.setMediaItem(MediaItem.fromUri(e.url));it.prepare();it.playWhenReady=true}
        info.text="Yayın akışı yükleniyor...";progress.visibility=View.GONE
        loadPreviewEpg(e){text,pct->if(token==seq&&list.isAttachedToWindow&&!playing){info.text=text;progress.visibility=if(pct==null)View.GONE else View.VISIBLE;progress.progress=pct?:0}}
      }
      if(mobile())add(right,button("⛶ Tam ekran"){selected?.let{play(it)}})
      mobilePreview={pos->items.getOrNull(pos)?.let{select(it,true)}}
      list.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{override fun onViewAttachedToWindow(v:View){list.post{if(list.isAttachedToWindow&&!playing&&tab=="Canlı TV"&&contentView===list&&preview==null){val initial=livePreviewEntry?:entries.firstOrNull{it.type=="Canlı TV"&&!locked(it.type,it.group)&&Regex("bein\\s*sports?\\s*1(?![0-9])",RegexOption.IGNORE_CASE).containsMatchIn(it.name.replace('İ','I'))};if(initial!=null)select(initial,false) else title.text="Lütfen bir kanal seçiniz"}}};override fun onViewDetachedFromWindow(v:View){seq++;stopPreview()}})

    }else body.addView(list,LinearLayout.LayoutParams(-1,0,1f));contentView=list;
    if(poster){list.setSelector(GradientDrawable().apply{setColor(Color.TRANSPARENT);setStroke(dp(4),0xffff304c.toInt());cornerRadius=dp(6).toFloat()});list.setDrawSelectorOnTop(true)}
    list.adapter=itemAdapter(items,poster);
    list.setOnItemClickListener{_,_,p,_->if(tab=="Canlı TV")mobilePreview?.invoke(p) else openEntry(items[p])};
    list.setOnItemLongClickListener{_,_,p,_->val set=prefs.getStringSet("favorites",emptySet())!!.toMutableSet();
    if(!set.add(items[p].name))set.remove(items[p].name);
    prefs.edit().putStringSet("favorites",set).apply();
    msg("Favoriler güncellendi");
    true}}
 private fun hideOverlay(){
    overlay?.let{playbackRoot.removeView(it)}
    overlay=null
    playbackRoot.getChildAt(0).layoutParams=FrameLayout.LayoutParams(-1,-1)
    playbackRoot.getChildAt(0).requestFocus()
 }
 private fun liveChannels():List<Entry>{
    val e=current?:return emptyList()
    return entries.filter{it.type=="Canlı TV" && it.group==e.group}
 }
 private fun tuneLive(e:Entry){
    val p=player?:return
    if(current?.url==e.url)return
    current=e
    livePreviewEntry=e
    rememberEntry(e)
    p.setMediaItem(MediaItem.fromUri(e.url))
    p.prepare()
    p.playWhenReady=true
 }
 private var channelBanner:View?=null
 private fun showChannelBanner(){channelBanner?.let{playbackRoot.removeView(it)};val e=current?:return;val bar=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL;background=panel();setPadding(dp(16),0,dp(16),0)};bar.addView(label("${liveChannels().indexOf(e)+1}",22f));if(e.image.isNotBlank())bar.addView(artwork(e.image,false),LinearLayout.LayoutParams(dp(65),-1));bar.addView(label(e.name,22f),LinearLayout.LayoutParams(0,-1,1f));playbackRoot.addView(bar,FrameLayout.LayoutParams(-1,dp(48),android.view.Gravity.BOTTOM));channelBanner=bar;bar.postDelayed({if(channelBanner===bar){(bar.parent as? ViewGroup)?.removeView(bar);channelBanner=null}},2000)}
 private fun channelOverlay(){channelBanner?.let{playbackRoot.removeView(it)};channelBanner=null;
    if(overlay!=null){hideOverlay();return}
    val e=current?:return
    val channels=liveChannels()
    if(channels.isEmpty())return
    val panel=column().apply{setBackgroundColor(0xee17243a.toInt())}
    add(panel,label(categoryNames["Canlı TV:"+e.group]?:"Kanallar"))
    val list=ListView(this)
    panel.addView(list,LinearLayout.LayoutParams(-1,0,1f))
    list.adapter=itemAdapter(channels,false)
    list.setOnItemClickListener{_,_,pos,_->
        val selected=channels[pos]
        if(current?.url==selected.url)hideOverlay()
        else tuneLive(selected)
    }
    playbackRoot.addView(panel,FrameLayout.LayoutParams(dp(300),-1,android.view.Gravity.LEFT))
    overlay=panel
    playbackRoot.getChildAt(0).layoutParams=FrameLayout.LayoutParams((resources.displayMetrics.widthPixels-dp(320)).coerceAtLeast(dp(120)),(resources.displayMetrics.heightPixels*0.78).toInt(),android.view.Gravity.RIGHT or android.view.Gravity.CENTER_VERTICAL)
    list.requestFocus()
    list.setSelection(channels.indexOf(e).coerceAtLeast(0))
 }
 override fun dispatchKeyEvent(event:android.view.KeyEvent):Boolean{
    if(playing && current?.type=="Canlı TV" && event.keyCode==android.view.KeyEvent.KEYCODE_GUIDE){if(event.action==android.view.KeyEvent.ACTION_UP)current?.let{epg(it)};return true}
    if(playing && current?.type=="Canlı TV" && overlay==null){
        when(event.keyCode){
            android.view.KeyEvent.KEYCODE_DPAD_CENTER,android.view.KeyEvent.KEYCODE_ENTER -> {
                if(event.action==android.view.KeyEvent.ACTION_UP){if(guideButton?.visibility==View.VISIBLE){guideButton?.visibility=View.GONE;current?.let{epg(it)}}else showGuide()}
                return true
            }
            android.view.KeyEvent.KEYCODE_DPAD_UP,android.view.KeyEvent.KEYCODE_DPAD_DOWN,
            android.view.KeyEvent.KEYCODE_CHANNEL_UP,android.view.KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                if(event.action==android.view.KeyEvent.ACTION_DOWN && event.repeatCount==0){
                    val channels=liveChannels()
                    if(channels.isNotEmpty()){
                        val index=channels.indexOf(current).coerceAtLeast(0)
                        val step=if(event.keyCode==android.view.KeyEvent.KEYCODE_DPAD_UP || event.keyCode==android.view.KeyEvent.KEYCODE_CHANNEL_UP)1 else -1
                        tuneLive(channels[(index+step+channels.size)%channels.size]);showChannelBanner()
                    }
                }
                return true
            }
        }
    }
    return super.dispatchKeyEvent(event)
 }
 private fun episodes(e:Entry){val focus=currentFocus;msg("Sezonlar yükleniyor");Thread{try{val data=JSONObject(get(api("get_series_info")+"&series_id="+enc(e.seriesId)));val o=data.getJSONObject("episodes");val seasons=o.keys().asSequence().sortedBy{it.toIntOrNull()?:Int.MAX_VALUE}.toList();runOnUiThread{if(!isDestroyed&&!playing&&tab=="Dizi"&&focus?.isAttachedToWindow==true)seriesDetails(e,data,o,seasons)}}catch(ex:Exception){runOnUiThread{msg("Sezonlar yüklenemedi")}}}.start()}
 private fun seriesDetails(e:Entry,data:JSONObject,o:JSONObject,seasons:List<String>){val c=column();add(c,label(e.name,24f).apply{typeface=Typeface.DEFAULT_BOLD});val row=LinearLayout(this);c.addView(row,LinearLayout.LayoutParams(-1,0,1f));val left=column();val right=column();row.addView(detailScroll(left),LinearLayout.LayoutParams(0,-1,1f));row.addView(detailScroll(right),LinearLayout.LayoutParams(0,-1,2f));right.addView(artwork(e.image,false),LinearLayout.LayoutParams(-1,dp(140)));add(right,label(metadata(data.optJSONObject("info")?:JSONObject())+"\n\n${seasons.size} sezon",18f));val d=detailDialog(c);for(k in seasons)add(left,button("Sezon $k"){d.dismiss();seasonEpisodes(e,data,o,seasons,k)});add(c,button("GERİ"){d.dismiss()});detailShow(d);left.getChildAt(0)?.requestFocus()}
 private fun seasonEpisodes(e:Entry,data:JSONObject,o:JSONObject,seasons:List<String>,k:String){val a=o.getJSONArray(k);val xs=(0 until a.length()).map{a.getJSONObject(it)}.sortedBy{it.optString("episode_num").toIntOrNull()?:Int.MAX_VALUE};val names=xs.map{it.optString("episode_num")+" • "+it.optString("title")}.toTypedArray();val back={seriesDetails(e,data,o,seasons)};val d=TurboDialogBuilder().setTitle("${e.name} • Sezon $k").setItems(names){_,i->playEpisode(e,data,o,seasons,k,i)}.setNegativeButton("Geri"){_,_->back()}.create();d.setOnCancelListener{back()};d.show()}
 private fun playEpisode(e:Entry,data:JSONObject,o:JSONObject,seasons:List<String>,k:String,i:Int){val a=o.getJSONArray(k);val xs=(0 until a.length()).map{a.getJSONObject(it)}.sortedBy{it.optString("episode_num").toIntOrNull()?:Int.MAX_VALUE};val x=xs.getOrNull(i)?:return;returnPlayback={seasonEpisodes(e,data,o,seasons,k)};play(Entry(x.optString("title"),stream("series",x.getString("id"),x.optString("container_extension","mp4")),"Dizi",id=x.getString("id")),e);val nk=seasons.getOrNull(seasons.indexOf(k)+1);nextEpisode=if(i+1<xs.size){{playEpisode(e,data,o,seasons,k,i+1)}}else if(nk!=null){{playEpisode(e,data,o,seasons,nk,0)}}else null}
 private fun play(e:Entry,historyEntry:Entry=e){stopPreview();rememberEntry(historyEntry);
    if(prefs.getString(if(e.type=="Canlı TV") "livePlayer" else "vodPlayer","Dahili oynatıcı")=="VLC"){try{startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(e.url),"video/*").setPackage("org.videolan.vlc"));
    return}catch(ex:Exception){msg("VLC bulunamadı, dahili oynatıcı açılıyor")}};
    if(!playing){val oldRoot=findViewById<ViewGroup>(android.R.id.content).getChildAt(0);val oldFocus=currentFocus;restoreBrowse={restoreScreen(oldRoot,oldFocus)}};savePosition();nextEpisode=null;retryHandler.removeCallbacks(positionTick)
    player?.release();
    val view=PlayerView(this);view.resizeMode=androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT;
    current=e;
    overlay=null;
    playbackRoot=FrameLayout(this);
    playbackRoot.addView(view,FrameLayout.LayoutParams(-1,-1));
    setContentView(playbackRoot);
    if(mobile()){requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;val close=button("↙"){rotationPlayback=false;onBackPressed()};playbackRoot.addView(close,FrameLayout.LayoutParams(dp(56),dp(48),android.view.Gravity.TOP or android.view.Gravity.END))}
    if(e.type=="Canlı TV"){val guide=button("EPG"){current?.let{epg(it)}};guide.visibility=View.GONE;guideButton=guide;playbackRoot.addView(guide,FrameLayout.LayoutParams(dp(80),dp(48),android.view.Gravity.BOTTOM or android.view.Gravity.END));view.setOnTouchListener{_,event->if(event.action==android.view.MotionEvent.ACTION_UP){showGuide();true}else true}};view.useController=e.type!="Canlı TV";
    if(e.type!="Canlı TV"){view.findViewById<View>(androidx.media3.ui.R.id.exo_settings)?.setOnClickListener{trackMenu()}}
    playing=true;
    player=ExoPlayer.Builder(this).build().also{view.player=it;installRetry(it,false);
    it.trackSelectionParameters=it.trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT,true).build();it.setMediaItem(MediaItem.fromUri(e.url));
    if(e.type!="Canlı TV")it.seekTo(prefs.getLong(positionKey(e),0));it.addListener(object:androidx.media3.common.Player.Listener{override fun onPlaybackStateChanged(state:Int){if(state==androidx.media3.common.Player.STATE_ENDED){prefs.edit().remove(positionKey(e)).apply();offerNext(it)}}});it.prepare();
    it.playWhenReady=true};retryHandler.postDelayed(positionTick,5000);
    view.requestFocus()}
 private fun trackMenu(){
    TurboDialogBuilder().setTitle("Oynatma ayarları").setItems(arrayOf("Ses", "Altyazı")){_,i->showTrackOptions(i==1)}.show()
 }
 private fun showTrackOptions(subtitle:Boolean){
    val p=player?:return
    val type=if(subtitle) androidx.media3.common.C.TRACK_TYPE_TEXT else androidx.media3.common.C.TRACK_TYPE_AUDIO
    val tracks=p.currentTracks.groups.filter{it.type==type}.flatMap{g->(0 until g.length).filter{g.isTrackSupported(it)}.map{g to it}}
    if(subtitle&&tracks.isEmpty()){
      TurboDialogBuilder().setTitle("Altyazı").setMessage(if(p.playbackState==androidx.media3.common.Player.STATE_BUFFERING) "Yayın yükleniyor. Lütfen tekrar deneyiniz." else "Bu içerikte altyazı bulunmuyor.").setPositiveButton("TAMAM",null).show();return
    }
    val names=arrayOf(if(subtitle) "Kapalı" else "Otomatik")+tracks.mapIndexed{index,(g,j)->
      val f=g.getTrackFormat(j);val lang=f.language?.takeIf{it.isNotBlank()&&it!="und"}?.let{java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.forLanguageTag("tr"))};f.label?.takeIf{it.isNotBlank()}?:lang?:"Parça ${index+1}"
    }.toTypedArray()
    val params=p.trackSelectionParameters
    val selected=if(params.disabledTrackTypes.contains(type)) 0 else tracks.indexOfFirst{(g,j)->params.overrides[g.mediaTrackGroup]?.trackIndices?.contains(j)==true}+1
    val d=TurboDialogBuilder().setTitle(if(subtitle) "ALTYAZI SEÇİMİ" else "SES SEÇİMİ").setSingleChoiceItems(names,selected){dialog,n->
      val b=params.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,subtitle&&n==0)
      if(n>0){val(g,j)=tracks[n-1];b.setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup,j))}
      p.trackSelectionParameters=b.build();dialog.dismiss()
    }.setNegativeButton("GERİ",null).create();d.show()
 }

 private inner class TurboDialogBuilder {
    private var heading="";private var message="";private var custom:View?=null
    private var items:Array<String>?=null;private var selected=-1;private var checks:BooleanArray?=null
    private var itemAction:((android.content.DialogInterface,Int)->Unit)?=null
    private var checkAction:((android.content.DialogInterface,Int,Boolean)->Unit)?=null
    private var positive:Pair<String,((android.content.DialogInterface,Int)->Unit)?>?=null
    private var negative:Pair<String,((android.content.DialogInterface,Int)->Unit)?>?=null
    fun setTitle(t:String)=apply{heading=t}
    fun setMessage(t:String)=apply{message=t}
    fun setView(v:View)=apply{custom=v}
    fun setItems(a:Array<String>,f:(android.content.DialogInterface,Int)->Unit)=apply{items=a;itemAction=f}
    fun setSingleChoiceItems(a:Array<String>,i:Int,f:(android.content.DialogInterface,Int)->Unit)=apply{items=a;selected=i;itemAction=f}
    fun setMultiChoiceItems(a:Array<String>,b:BooleanArray,f:(android.content.DialogInterface,Int,Boolean)->Unit)=apply{items=a;checks=b;checkAction=f}
    fun setPositiveButton(t:String,f:((android.content.DialogInterface,Int)->Unit)?)=apply{positive=t to f}
    fun setNegativeButton(t:String,f:((android.content.DialogInterface,Int)->Unit)?)=apply{negative=t to f}
    fun create():android.app.Dialog {
      val d=android.app.Dialog(this@MainActivity);d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
      val c=column();c.background=dialogPanel();c.setPadding(dp(20),dp(14),dp(20),dp(14))
      add(c,label(heading,24f).apply{gravity=17;typeface=Typeface.DEFAULT_BOLD})
      val inner=column();val scroll=ScrollView(this@MainActivity).apply{isFillViewport=false;isScrollbarFadingEnabled=false;addView(inner)}
      c.addView(scroll,LinearLayout.LayoutParams(-1,-2).apply{weight=1f})
      if(message.isNotBlank())add(inner,label(message,18f));custom?.let{add(inner,it)}
      var focus:View?=custom
      items?.forEachIndexed{i,t->val b=button((if(checks!=null)if(checks!![i])"✓  " else "□  " else if(i==selected)"●  " else "")+t){if(checks!=null){checks!![i]=!checks!![i];checkAction?.invoke(d,i,checks!![i]);(inner.getChildAt(i) as? Button)?.text=(if(checks!![i])"✓  " else "□  ")+tr(t)}else{d.dismiss();itemAction?.invoke(d,i)}};b.gravity=android.view.Gravity.CENTER_VERTICAL;add(inner,b);if(focus==null||i==selected)focus=b}
      val actions=LinearLayout(this@MainActivity)
      for((pair,which) in listOf(negative to -2,positive to -1)){if(pair!=null){val b=button(pair.first){d.dismiss();pair.second?.invoke(d,which)};actions.addView(b,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(4),0,dp(4),0)});if(focus==null)focus=b}}
      if(actions.childCount>0)add(c,actions)
      d.setContentView(c);d.setOnShowListener{d.window?.setBackgroundDrawableResource(android.R.color.transparent);d.window?.setLayout((resources.displayMetrics.widthPixels*.65f).toInt(),if((items?.size?:0)>4||message.length>350)(resources.displayMetrics.heightPixels*.82f).toInt() else -2);focus?.requestFocus()};return d
    }
    fun show():android.app.Dialog=create().also{it.show()}
 }
 private fun dialogPanel()=GradientDrawable().apply{setColor(0xff08152d.toInt());cornerRadius=dp(14).toFloat();setStroke(dp(2),0xff438dff.toInt())}
 private fun msg(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
 override fun onBackPressed(){if(overlay!=null){hideOverlay();return};if(playing){val restore=restoreBrowse;val next=returnPlayback;restoreBrowse=null;returnPlayback=null;if(restore!=null){restore();refreshRecent?.invoke();next?.invoke()}else show(tab);return};if(!authenticated){super.onBackPressed();return};if(tab in listOf("Film","Dizi","Canlı TV")&&categoryView?.hasFocus()!=true){categoryView?.requestFocus();return};if(tab=="Profiller")show("Ayarlar") else if(tab!="Ana Sayfa")show("Ana Sayfa") else super.onBackPressed()}
 override fun onStart(){super.onStart();foreground=true;if(playing){retryHandler.removeCallbacks(positionTick);retryHandler.postDelayed(positionTick,5000)}}
 override fun onStop(){savePosition();nextDialog?.dismiss();foreground=false;retryHandler.removeCallbacksAndMessages(null);stopPreview();stopIntro();player?.pause();super.onStop()}
 override fun onDestroy(){savePosition();sleepHandler.removeCallbacksAndMessages(null);foreground=false;retryHandler.removeCallbacksAndMessages(null);images.evictAll();stopPreview();stopIntro();generation++;player?.release();imagePool.shutdownNow();searchPool.shutdownNow();super.onDestroy()}
}
