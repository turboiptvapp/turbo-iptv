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
 private var current:Entry?=null
 private var overlay:View?=null
 private lateinit var playbackRoot:FrameLayout
 private val images=android.util.LruCache<String,android.graphics.Bitmap>(120)
 private val searchPool=java.util.concurrent.Executors.newSingleThreadExecutor()
 private val imagePool=java.util.concurrent.Executors.newFixedThreadPool(4)
 private val entries=mutableListOf<Entry>()
 private lateinit var body:LinearLayout
 private lateinit var menu:LinearLayout
 private var player:ExoPlayer?=null
 private var playing=false
 private var tab="Ana Sayfa"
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
 private fun subscriptionWarning(){val days=daysLeft()?:return;
    if(days !in listOf(7L,3L,2L,1L)&&days>0)return;
    val day=java.text.SimpleDateFormat("yyyyMMdd",java.util.Locale.US).format(java.util.Date());
    val key="warn_"+sessionServer.hashCode()+"_"+sessionUser.hashCode()+"_"+day+"_"+days;
    if(prefs.getBoolean(key,false))return;
    val d=android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar_Fullscreen);
    val c=column().apply{gravity=17;
    setPadding(dp(40),dp(30),dp(40),dp(30));
    setBackgroundColor(Color.rgb(12,16,25))};
    add(c,label("ABONELİK UYARISI",32f).apply{gravity=17;
    setTextColor(if(days<=2)red else Color.YELLOW)});
    add(c,label(if(days>0) "Aboneliğinizin bitmesine $days gün kaldı. Lütfen sağlayıcınız ile iletişime geçiniz." else "Abonelik süreniz dolmuştur. Lütfen sağlayıcınız ile iletişime geçiniz.",24f).apply{gravity=17});
    val ok=button("TAMAM"){prefs.edit().putBoolean(key,true).apply();
    d.dismiss()};
    add(c,ok);
    d.setContentView(c);
    d.setCancelable(false);
    d.show();
    ok.requestFocus()}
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
        item.setOnClickListener{show(pages[i])}
        row.addView(item,LinearLayout.LayoutParams(0,-1,1f).apply{setMargins(dp(5),dp(8),dp(5),dp(8))})
        if(first==null)first=item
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
    body.addView(footer,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
    first?.requestFocus()
 }

 private var loginStatus:TextView?=null
 private var intro:android.media.MediaPlayer?=null
 private var loadingBar:ProgressBar?=null
 private var loadingText:TextView?=null
 private fun stopIntro(){intro?.release();intro=null}
 private fun loadingScreen(){val c=column().apply{gravity=17;background=backdrop()};setContentView(c);c.addView(brand(),LinearLayout.LayoutParams(dp(440),dp(170)));loadingText=label("%0 — Hesap doğrulanıyor");add(c,loadingText!!);loadingBar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;progressTintList=android.content.res.ColorStateList.valueOf(0xffff3445.toInt())};c.addView(loadingBar,LinearLayout.LayoutParams(dp(300),dp(24)));loginStatus=null}
 private fun progress(token:Int,p:Int,text:String){runOnUiThread{if(token==generation&&!isDestroyed){loadingBar?.progress=p;loadingText?.text="%$p — $text"}}}
 private val prefs by lazy { getSharedPreferences("turbo",MODE_PRIVATE) }
 private val red=Color.rgb(195,28,43)
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun brand()=ImageView(this).apply{setImageResource(R.drawable.home_brand);scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="TURBO IPTV player"}
 private fun backdrop()=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0xff18060d.toInt(),0xff03070d.toInt(),0xff081b30.toInt()))
 private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
 private fun label(s:String,size:Float=18f)=TextView(this).apply { text=s;textSize=size;setTextColor(Color.WHITE);setPadding(dp(8),dp(8),dp(8),dp(8)) }
 private fun button(s:String,action:()->Unit)=Button(this).apply { text=s;isAllCaps=false;setTextColor(Color.WHITE);isFocusable=true;setPadding(dp(12),dp(5),dp(12),dp(5)); val states=android.graphics.drawable.StateListDrawable(); for(state in arrayOf(intArrayOf(android.R.attr.state_focused),intArrayOf())) { states.addState(state,GradientDrawable().apply { setColor(if(state.isNotEmpty()) 0xff701522.toInt() else 0xff101a28.toInt());setStroke(dp(if(state.isNotEmpty())2 else 1),if(state.isNotEmpty())0xffff3445.toInt() else 0xff405b73.toInt());cornerRadius=dp(10).toFloat() }) };background=states;setOnClickListener { action() } }
 private fun add(parent:LinearLayout,v:View){parent.addView(v,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(5) })}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);
    if(savedInstanceState!=null){startHome();
    return};
    val splash=android.widget.FrameLayout(this).apply{setBackgroundColor(Color.rgb(16,19,27))};
    val mark=ImageView(this).apply{setImageResource(R.drawable.turbo_logo);
    scaleType=ImageView.ScaleType.FIT_CENTER;
    alpha=0f;
    scaleX=0.65f;
    scaleY=0.65f};
    val size=minOf(resources.displayMetrics.widthPixels,resources.displayMetrics.heightPixels)*2/3;
    splash.addView(mark,android.widget.FrameLayout.LayoutParams(size,size,android.view.Gravity.CENTER));
    for(gravity in listOf(android.view.Gravity.LEFT,android.view.Gravity.RIGHT)){val bolt=label("ϟ",80f).apply{setTextColor(red);
    setShadowLayer(12f,0f,0f,Color.RED);
    alpha=0.3f};
    splash.addView(bolt,android.widget.FrameLayout.LayoutParams(-2,-2,gravity or android.view.Gravity.CENTER_VERTICAL).apply{leftMargin=dp(24);
    rightMargin=dp(24)});
    android.animation.ObjectAnimator.ofFloat(bolt,"alpha",0.3f,1f,0.5f,1f).apply{duration=1800;
    start()}};
    setContentView(splash);
    if(prefs.getBoolean("introSound",true)){runCatching{intro=android.media.MediaPlayer.create(this,R.raw.thunder_intro);
    intro?.setOnCompletionListener{stopIntro()};
    intro?.start()}};
    mark.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(1000).start();
    mark.postDelayed({if(!isFinishing&&!isDestroyed)mark.animate().alpha(0f).scaleX(1.08f).scaleY(1.08f).setDuration(450).withEndAction{if(!isFinishing&&!isDestroyed)startHome()}.start()},2550)}
 private fun startHome(){if(prefs.getString("mode","")=="xtream"){sessionServer=prefs.getString("server","")!!;sessionUser=prefs.getString("user","")!!;sessionPass=prefs.getString("pass","")!!;remember=true;if(sessionServer.isNotBlank()&&sessionUser.isNotBlank()&&sessionPass.isNotBlank()){refresh();return}};login()}
 private fun login(){loadingBar=null;loadingText=null;generation++;authenticated=false;accountInfo=null;tab="Giriş";val root=ScrollView(this).apply{setBackgroundColor(Color.rgb(12,16,25))};body=column().apply{setPadding(dp(24),dp(12),dp(24),dp(12))};root.addView(body,android.widget.FrameLayout.LayoutParams(dp(420),-2,android.view.Gravity.CENTER_HORIZONTAL));root.background=backdrop();setContentView(root);body.addView(brand(),LinearLayout.LayoutParams(-1,dp(140)));loginStatus=label("Profil Girişi",24f).apply{gravity=17;typeface=Typeface.DEFAULT_BOLD};add(body,loginStatus!!);profile()}

 private fun show(page:String){ if(!authenticated){login();return}; player?.release();player=null;playing=false;overlay=null;tab=page
 if(page in listOf("Canlı TV","Film","Dizi")){browse(page);return}
 if(page=="Ayarlar"){body=column().apply{background=backdrop();setPadding(dp(32),dp(8),dp(32),dp(8))};setContentView(body);val top=LinearLayout(this);top.addView(button("‹ Ana Sayfa"){show("Ana Sayfa")},LinearLayout.LayoutParams(dp(140),-2));top.addView(label("AYARLAR",28f).apply{gravity=17;typeface=Typeface.DEFAULT_BOLD},LinearLayout.LayoutParams(0,-2,1f));top.addView(View(this),LinearLayout.LayoutParams(dp(140),1));add(body,top);settings();return}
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
 private fun field(h:String,v:String,secret:Boolean=false)=EditText(this).apply {hint=h;setText(v);setSingleLine(true);inputType=if(secret)129 else 1;setTextColor(Color.WHITE);setHintTextColor(Color.LTGRAY);background=panel();setPadding(dp(14),dp(8),dp(14),dp(8));setOnFocusChangeListener{v,f->v.background=panel(f)}}
 private fun profile(){val c=column();
    if(authenticated){val scroll=ScrollView(this);
    scroll.addView(c);
    body.addView(scroll)}else add(body,c);
    val modes=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL};
    val code=RadioButton(this).apply{id=View.generateViewId();
    text="Sunucu Kodu";
    setTextColor(Color.WHITE)};
    val url=RadioButton(this).apply{id=View.generateViewId();
    text="Sunucu URL";
    setTextColor(Color.WHITE)};
    modes.addView(code);
    modes.addView(url);
    add(c,modes);
    val server=field("Sunucu kodunuzu girin","");
    val user=field("Kullanıcı adı","");
    val pass=field("Şifre","",true);
    val keep=CheckBox(this).apply{text="Beni hatırla";
    setTextColor(Color.WHITE);
    isChecked=true};
    modes.setOnCheckedChangeListener{_,id->server.setText("");
    server.hint=if(id==code.id)"Sunucu kodunuzu girin" else "http://sunucu:port"};
    modes.check(code.id);
    for(v in listOf(server,user,pass,keep))add(c,v);
    add(c,button("GİRİŞ YAP"){val raw=server.text.toString().trim().trimEnd('/');
    val address=if(modes.checkedRadioButtonId==code.id)serverCodes[raw] else if(valid(raw))raw else "http://$raw";
    if(address==null){msg("Geçersiz sunucu kodu");
    return@button};
    if(!valid(address)||runCatching{java.net.URI.create(address).host}.getOrNull().isNullOrBlank()||user.text.isBlank()||pass.text.isBlank()){msg("Giriş bilgilerini kontrol edin");
    return@button};
    sessionServer=address;
    sessionUser=user.text.toString();
    sessionPass=pass.text.toString();
    remember=keep.isChecked;
    refresh()});
    if(authenticated)add(c,button("Çıkış yap"){logout()}) else add(c,button("ÇIKIŞ"){finish()})}
 private fun logout(){prefs.edit().remove("mode").remove("server").remove("user").remove("pass").remove("m3u").apply();sessionServer="";sessionUser="";sessionPass="";entries.clear();login()}
 private fun choose(title:String,key:String,options:Array<String>,values:Array<String> = options){val selected=values.indexOf(prefs.getString(key,values[0])).coerceAtLeast(0);android.app.AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(options,selected){d,i->prefs.edit().putString(key,values[i]).apply();d.dismiss();show("Ayarlar");if(key=="format"&&authenticated)refresh()}.setNegativeButton("İptal",null).show()}
 private fun settings(){val scroll=ScrollView(this);
    val c=column();
    scroll.addView(c);
    body.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));
    add(c,label("Otomatik yenileme: Açılışta"));
    add(c,button("Açılış sesi: "+if(prefs.getBoolean("introSound",true))"Açık" else "Kapalı"){prefs.edit().putBoolean("introSound",!prefs.getBoolean("introSound",true)).apply();
    show("Ayarlar")});
    add(c,button("Şimdi yenile"){refresh()});
    add(c,button("Hesabınız"){account()});
    add(c,button("Sunucu değiştir / Yeni hesap ekle"){show("Profiller")});
    add(c,button("Dil: Türkçe"){msg("Bu sürüm Türkçe. Diğer diller henüz desteklenmiyor.")});
    add(c,button("Film ve dizi oynatıcısı: "+prefs.getString("vodPlayer","Dahili oynatıcı")){choose("Film ve dizi oynatıcısı","vodPlayer",arrayOf("Dahili oynatıcı","VLC"))});
    add(c,button("Yayın formatı: "+prefs.getString("format","ts")){choose("Yayın formatı","format",arrayOf("MPEG-TS","HLS"),arrayOf("ts","m3u8"))});
    add(c,button("Canlı TV oynatıcısı: "+prefs.getString("livePlayer","Dahili oynatıcı")){choose("Canlı TV oynatıcısı","livePlayer",arrayOf("Dahili oynatıcı","VLC"))});
    add(c,button("İzleme geçmişini sil"){android.app.AlertDialog.Builder(this).setTitle("İzleme geçmişi silinsin mi?").setPositiveButton("Sil"){_,_->prefs.edit().remove("recent").apply();
    msg("Geçmiş silindi")}.setNegativeButton("İptal",null).show()});
    add(c,button("Çıkış yap"){logout()});
    add(c,button("Ebeveyn kilidi"){parental()});add(c,label("TURBO IPTV player v1.8"))}
 private fun account(){if(sessionServer.isBlank()){msg("Xtream hesabı kayıtlı değil");
    show("Profiller");
    return};
    val token=generation;
    msg("Hesap bilgileri alınıyor");
    Thread{try{val o=JSONObject(get(api(""))).getJSONObject("user_info");
    val expiry=o.optString("exp_date").toLongOrNull()?.let{java.text.SimpleDateFormat("dd.MM.yyyy",java.util.Locale.getDefault()).format(java.util.Date(it*1000))}?:"Belirtilmemiş";
    val info=listOf("Sunucu: "+sessionServer,"Kullanıcı: "+sessionUser,"Durum: "+o.optString("status","Bilinmiyor"),"Bitiş: "+expiry,"Aktif bağlantı: "+o.optString("active_cons","?"),"Maksimum bağlantı: "+o.optString("max_connections","?")).joinToString("\n");
    runOnUiThread{if(!isDestroyed&&token==generation)android.app.AlertDialog.Builder(this).setTitle("Hesabınız").setMessage(info).setPositiveButton("Tamam",null).show()}}catch(e:Exception){runOnUiThread{if(!isDestroyed)msg("Hesap bilgileri alınamadı")}}}.start()}
 private fun valid(s:String)=s.startsWith("http://",true)||s.startsWith("https://",true)
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 private fun get(s:String):String {val c=URL(s).openConnection() as java.net.HttpURLConnection;try{c.connectTimeout=15000;c.readTimeout=45000;c.instanceFollowRedirects=true;c.setRequestProperty("User-Agent","Mozilla/5.0 TURBO IPTV/1.8");c.setRequestProperty("Accept","*/*");val code=c.responseCode;if(code !in 200..299)throw IllegalStateException("HTTP $code");return c.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()}.trimStart('\uFEFF')}finally{c.disconnect()}}
 private fun error(e:Exception):String=when(e){is java.net.UnknownHostException->"Sunucu adresi bulunamadı";is java.net.SocketTimeoutException->"Sunucu zaman aşımı";is java.net.ConnectException->"Sunucuya bağlantı kurulamadı";is javax.net.ssl.SSLException->"SSL bağlantı hatası";is org.json.JSONException->"Sunucu beklenen JSON verisini göndermedi";is IllegalStateException->e.message?.takeIf{it.startsWith("HTTP ")||it=="Hesap doğrulanamadı"||it=="İçerik bulunamadı"}?:"Sunucu yanıtı geçersiz";else->"Bağlantı hatası"}
 private fun api(action:String):String {val s=sessionServer;val u=enc(sessionUser);val p=enc(sessionPass);return "$s/player_api.php?username=$u&password=$p"+(if(action.isBlank()) "" else "&action=$action")}
 private fun stream(kind:String,id:String,ext:String):String {val s=sessionServer;val u=enc(sessionUser);val p=enc(sessionPass);return "$s/$kind/$u/$p/$id.$ext"}
 private fun refresh(){val mode="xtream";
    if(sessionServer.isBlank()){show("Profiller");
    return};
    val token=++generation;
    loadingScreen();
    progress(token,10,"Hesap doğrulanıyor");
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
    try{val a=JSONArray(get(api(action)));
    for(i in 0 until a.length()){val o=a.getJSONObject(i);
    val id=o.optString(if(kind=="series")"series_id" else "stream_id");
    if(id.isBlank())continue;
    result.add(Entry(o.optString("name"),if(kind=="series")"" else stream(kind,id,if(kind=="live")prefs.getString("format","ts")!! else o.optString("container_extension","mp4")),type,o.optString("category_id"),if(kind=="series")id else "",o.optString(if(kind=="series")"cover" else "stream_icon"),id))}}catch(e:Exception){warnings.add("$type: ${error(e)}")};
    progress(token,when(kind){"live"->40;"movie"->75;
    else->100},when(kind){"live"->"Filmler yükleniyor";"movie"->"Diziler yükleniyor";
    else->"Yükleme tamamlandı"})}};
    runOnUiThread{if(token==generation&&!isDestroyed){entries.clear();
    entries.addAll(result);
    categoryNames.clear();
    categoryNames.putAll(names);
    accountInfo=loadedInfo;
    listsCurrent=warnings.isEmpty();
    authenticated=true;
    val edit=prefs.edit();
    if(remember)edit.putString("mode","xtream").putString("server",sessionServer).putString("user",sessionUser).putString("pass",sessionPass) else edit.remove("mode").remove("server").remove("user").remove("pass");
    edit.apply();
    loginStatus=null;
    loadingBar=null;
    loadingText=null;
    show("Ana Sayfa");
    subscriptionWarning();
    msg("${result.size} içerik yüklendi"+if(warnings.isEmpty()) "" else " • "+warnings.joinToString("; "))}}}catch(e:Exception){runOnUiThread{if(token==generation&&!isDestroyed){val detail=when(e){is org.json.JSONException->"Giriş başarısız. Lütfen giriş bilgilerinizi kontrol edin.";is IllegalStateException->"Giriş başarısız. Lütfen giriş bilgilerinizi kontrol edin.";else->"Sunucuya bağlanılamadı. İnternet bağlantınızı ve sunucu adresini kontrol edin."};
    loadingText?.text=detail;
    android.app.AlertDialog.Builder(this).setTitle("Giriş başarısız").setMessage(detail).setCancelable(false).setPositiveButton("Tekrar dene"){_,_->refresh()}.setNegativeButton("Giriş bilgilerini değiştir"){_,_->login()}.show()}}}}.start()}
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
 private fun pin(action:()->Unit){val input=field("4 haneli PIN","",true).apply{inputType=18;filters=arrayOf(android.text.InputFilter.LengthFilter(4))};android.app.AlertDialog.Builder(this).setTitle("Ebeveyn PIN").setView(input).setPositiveButton("Tamam"){_,_->if(input.text.toString()==prefs.getString("parentPin","0000"))action() else msg("Yanlış PIN")}.setNegativeButton("İptal",null).show()}
 private fun parental(){pin{val types=arrayOf("Canlı TV","Film","Dizi","PIN değiştir");android.app.AlertDialog.Builder(this).setTitle("Ebeveyn kilidi").setItems(types){_,i->if(i==3){val input=field("Yeni 4 haneli PIN","",true).apply{inputType=18;filters=arrayOf(android.text.InputFilter.LengthFilter(4))};android.app.AlertDialog.Builder(this).setTitle("PIN değiştir").setView(input).setPositiveButton("Kaydet"){_,_->val v=input.text.toString();if(v.matches(Regex("[0-9]{4}")))prefs.edit().putString("parentPin",v).apply() else msg("4 rakam girin")}.setNegativeButton("İptal",null).show()}else{val type=types[i];val groups=entries.filter{it.type==type}.map{it.group}.distinct();val checked=groups.map{locked(type,it)}.toBooleanArray();android.app.AlertDialog.Builder(this).setTitle(type).setMultiChoiceItems(groups.map{groupName(type,it)}.toTypedArray(),checked){_,j,v->checked[j]=v}.setPositiveButton("Kaydet"){_,_->val locks=prefs.getStringSet("lockedGroups",emptySet())!!.toMutableSet();val allowed=prefs.getStringSet("allowedGroups",emptySet())!!.toMutableSet();groups.forEachIndexed{j,g->val k=lockKey(type,g);if(checked[j]){locks.add(k);allowed.remove(k)}else{locks.remove(k);allowed.add(k)}};prefs.edit().putStringSet("lockedGroups",locks).putStringSet("allowedGroups",allowed).apply()}.setNegativeButton("İptal",null).show()}}.show()}}
 private fun categoryIcon(name:String):String{val n=name.lowercase();return when{ "netflix" in n->"N";"amazon" in n||"prime" in n->"▶";"disney" in n->"✦";"spor" in n->"⚽";"komedi" in n->"☺";"korku" in n->"☾";"belgesel" in n->"◎";"aksiyon" in n->"⚡";else->"▣"}}
 private fun browse(page:String){val root=LinearLayout(this).apply{background=backdrop();setPadding(dp(8),dp(8),dp(8),dp(8))};setContentView(root)
    val side=column();root.addView(side,LinearLayout.LayoutParams(dp(190),-1));add(side,button("‹ Ana Sayfa"){show("Ana Sayfa")});add(side,label(page,22f))
    val all=entries.filter{it.type==page};val keys=listOf<String?>(null)+all.map{it.group}.distinct();val cats=ListView(this);side.addView(cats,LinearLayout.LayoutParams(-1,0,1f));cats.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,keys.map{g->if(g==null)"Tümü" else (if(locked(page,g))"🔒" else "")+"  "+groupName(page,g).replace(Regex("^TR\\|(?:DİZİ|FILM|FİLM)\\s*[►>]+\\s*",RegexOption.IGNORE_CASE),"").trim()})
    body=column();root.addView(body,LinearLayout.LayoutParams(0,-1,1f));val header=LinearLayout(this);header.addView(label(page,24f),LinearLayout.LayoutParams(0,-2,1f));val q=field(when(page){"Film"->"Filmlerde ara...";"Dizi"->"Dizilerde ara...";else->"Kanallarda ara..."},"");header.addView(q,LinearLayout.LayoutParams(dp(230),-2));add(body,header)
    activeGroup=null
    val handler=android.os.Handler(android.os.Looper.getMainLooper())
    var request=0
    var pending:Runnable?=null
    val unlocked=keys.filterNotNull().filterNot{locked(page,it)}.toHashSet()
    fun update(delay:Long=0){
        pending?.let{handler.removeCallbacks(it)}
        val token=++request
        val group=activeGroup
        val query=q.text.toString().trim().let{if(it.length>=3)it else ""}
        val task=Runnable{
            searchPool.execute{
                val result=all.filter{(if(group==null)it.group in unlocked else it.group==group)&&it.name.contains(query,true)}
                runOnUiThread{if(!isDestroyed&&root.isAttachedToWindow&&tab==page&&token==request)render(result)}
            }
        }
        pending=task;handler.postDelayed(task,delay)
    }
    cats.setOnItemClickListener{_,_,pos,_->val g=keys[pos];if(g!=null&&locked(page,g))pin{activeGroup=g;update()}else{activeGroup=g;update()}}
    q.hint="En az 3 karakter yazınız"
    var wasSearching=false
    q.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){val searching=(s?.toString()?.trim()?.length?:0)>=3;if(searching||wasSearching)update(if(searching)400 else 0);wasSearching=searching};override fun afterTextChanged(s:android.text.Editable?){}})
    update();cats.requestFocus()}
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
 private fun movieDetails(e:Entry){val panel=column();panel.addView(artwork(e.image,true),LinearLayout.LayoutParams(-1,dp(180)));val info=label(e.name);add(panel,info);val d=android.app.AlertDialog.Builder(this).setTitle(e.name).setView(panel).setPositiveButton("İZLE"){_,_->play(e)}.setNegativeButton("Geri",null).show();if(e.id.isNotBlank())Thread{try{val o=JSONObject(get(api("get_vod_info")+"&vod_id="+enc(e.id))).optJSONObject("info")?:JSONObject();val text=listOf(o.optString("plot"),o.optString("releasedate"),o.optString("duration"),o.optString("rating")).filter{it.isNotBlank()}.joinToString("\n");runOnUiThread{if(d.isShowing)info.text=text.ifBlank{e.name}}}catch(_:Exception){}}.start()}
 private fun render(items:List<Entry>){while(body.childCount>1)body.removeViewAt(1);
    visibleItems=items;
    if(items.isEmpty()){add(body,label("İçerik bulunamadı"));
    return};
    val poster=tab in listOf("Film","Dizi")&&items.any{it.image.isNotBlank()};
    val list:AbsListView=if(poster)GridView(this).apply{numColumns=4;
    horizontalSpacing=dp(5);
    verticalSpacing=dp(5)} else ListView(this);
    body.addView(list,LinearLayout.LayoutParams(-1,0,1f));
    list.adapter=itemAdapter(items,poster);
    list.setOnItemClickListener{_,_,p,_->openEntry(items[p])};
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
    val recent=prefs.getStringSet("recent",emptySet())!!.toMutableSet()
    recent.add(e.name)
    prefs.edit().putStringSet("recent",recent).apply()
    p.setMediaItem(MediaItem.fromUri(e.url))
    p.prepare()
    p.playWhenReady=true
 }
 private fun channelOverlay(){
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
    playbackRoot.getChildAt(0).layoutParams=FrameLayout.LayoutParams((resources.displayMetrics.widthPixels-dp(320)).coerceAtLeast(dp(120)),resources.displayMetrics.heightPixels/2,android.view.Gravity.RIGHT or android.view.Gravity.CENTER_VERTICAL)
    list.requestFocus()
    list.setSelection(channels.indexOf(e).coerceAtLeast(0))
 }
 override fun dispatchKeyEvent(event:android.view.KeyEvent):Boolean{
    if(playing && current?.type=="Canlı TV" && overlay==null){
        when(event.keyCode){
            android.view.KeyEvent.KEYCODE_DPAD_CENTER,android.view.KeyEvent.KEYCODE_ENTER -> {
                if(event.action==android.view.KeyEvent.ACTION_UP)channelOverlay()
                return true
            }
            android.view.KeyEvent.KEYCODE_DPAD_UP,android.view.KeyEvent.KEYCODE_DPAD_DOWN,
            android.view.KeyEvent.KEYCODE_CHANNEL_UP,android.view.KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                if(event.action==android.view.KeyEvent.ACTION_DOWN && event.repeatCount==0){
                    val channels=liveChannels()
                    if(channels.isNotEmpty()){
                        val index=channels.indexOf(current).coerceAtLeast(0)
                        val step=if(event.keyCode==android.view.KeyEvent.KEYCODE_DPAD_UP || event.keyCode==android.view.KeyEvent.KEYCODE_CHANNEL_UP)1 else -1
                        tuneLive(channels[(index+step+channels.size)%channels.size])
                    }
                }
                return true
            }
        }
    }
    return super.dispatchKeyEvent(event)
 }
 private fun episodes(e:Entry){msg("Bölümler yükleniyor");Thread{try{val o=JSONObject(get(api("get_series_info")+"&series_id="+enc(e.seriesId))).getJSONObject("episodes");val out=mutableListOf<Entry>();for(k in o.keys().asSequence().sortedBy{it.toIntOrNull()?:0}){val a=o.getJSONArray(k);for(i in 0 until a.length()){val x=a.getJSONObject(i);out.add(Entry("Sezon $k • "+x.optString("title"),stream("series",x.getString("id"),x.optString("container_extension","mp4")),"Dizi"))}};runOnUiThread{if(!isDestroyed)render(out)}}catch(ex:Exception){runOnUiThread{msg("Bölümler yüklenemedi")}}}.start()}
 private fun play(e:Entry){val recent=prefs.getStringSet("recent",emptySet())!!.toMutableSet();
    recent.add(e.name);
    prefs.edit().putStringSet("recent",recent).apply();
    if(prefs.getString(if(e.type=="Canlı TV") "livePlayer" else "vodPlayer","Dahili oynatıcı")=="VLC"){try{startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(e.url),"video/*").setPackage("org.videolan.vlc"));
    return}catch(ex:Exception){msg("VLC bulunamadı, dahili oynatıcı açılıyor")}};
    player?.release();
    val view=PlayerView(this);
    current=e;
    overlay=null;
    playbackRoot=FrameLayout(this);
    playbackRoot.addView(view,FrameLayout.LayoutParams(-1,-1));
    setContentView(playbackRoot);
    view.useController=e.type!="Canlı TV";
    playing=true;
    player=ExoPlayer.Builder(this).build().also{view.player=it;
    it.setMediaItem(MediaItem.fromUri(e.url));
    it.prepare();
    it.playWhenReady=true};
    view.requestFocus()}
 private fun msg(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
 override fun onBackPressed(){if(overlay!=null){hideOverlay();return};if(!authenticated){super.onBackPressed();return};if(playing||tab!="Ana Sayfa")show(if(playing)tab else "Ana Sayfa") else super.onBackPressed()}
 override fun onStop(){stopIntro();player?.pause();super.onStop()}
 override fun onDestroy(){stopIntro();generation++;player?.release();imagePool.shutdownNow();searchPool.shutdownNow();super.onDestroy()}
}
