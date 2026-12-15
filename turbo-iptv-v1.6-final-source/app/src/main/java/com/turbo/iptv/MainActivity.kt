    loadingText?.text=detail;
    android.app.AlertDialog.Builder(this).setTitle("Bağlantı kurulamadı").setMessage(detail).setCancelable(false).setPositiveButton("Tekrar dene"){_,_->refresh()}.setNegativeButton("Giriş bilgilerini değiştir"){_,_->login()}.show()}}}}.start()}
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
 private fun browse(page:String){val root=LinearLayout(this).apply{setBackgroundColor(0xff0c1019.toInt());
    setPadding(dp(8),dp(8),dp(8),dp(8))};
    setContentView(root);
    val side=column();
    root.addView(side,LinearLayout.LayoutParams(dp(190),-1));
    add(side,button("‹ Ana Sayfa"){show("Ana Sayfa")});
    add(side,label(page,22f));
    val all=entries.filter{it.type==page};
    val groups=all.map{it.group}.distinct();
    val cats=ListView(this);
    side.addView(cats,LinearLayout.LayoutParams(-1,0,1f));
    val keys=listOf<String?>(null)+groups;
    cats.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,keys.map{if(it==null)"Tümü" else categoryNames[page+":"+it]?:it.ifBlank{"Diğer"}});
    body=column();
    root.addView(body,LinearLayout.LayoutParams(0,-1,1f));
    add(body,label(page,24f));
    fun select(pos:Int){activeGroup=keys[pos];
    render(all.filter{activeGroup==null||it.group==activeGroup})};
    cats.setOnItemClickListener{_,_,pos,_->select(pos)};
    select(0);
    cats.requestFocus()}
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
 private fun hideOverlay(){overlay?.let{playbackRoot.removeView(it)};overlay=null;playbackRoot.getChildAt(0).requestFocus()}
 private fun channelOverlay(){if(overlay!=null){hideOverlay();return};val e=current?:return;val channels=entries.filter{it.type=="Canlı TV"&&it.group==e.group};val panel=column().apply{setBackgroundColor(0xee17243a.toInt())};add(panel,label(categoryNames["Canlı TV:"+e.group]?:"Kanallar"));val list=ListView(this);panel.addView(list,LinearLayout.LayoutParams(-1,0,1f));list.adapter=itemAdapter(channels,false);list.setOnItemClickListener{_,_,pos,_->play(channels[pos])};playbackRoot.addView(panel,FrameLayout.LayoutParams(dp(300),-1,android.view.Gravity.LEFT));overlay=panel;list.requestFocus();list.setSelection(channels.indexOf(e).coerceAtLeast(0))}
 override fun dispatchKeyEvent(event:android.view.KeyEvent):Boolean{if(playing&&current?.type=="Canlı TV"&&overlay==null&&event.keyCode in listOf(android.view.KeyEvent.KEYCODE_DPAD_CENTER,android.view.KeyEvent.KEYCODE_ENTER)){if(event.action==android.view.KeyEvent.ACTION_UP)channelOverlay();return true};return super.dispatchKeyEvent(event)}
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
 override fun onDestroy(){stopIntro();generation++;player?.release();imagePool.shutdownNow();super.onDestroy()}
}
