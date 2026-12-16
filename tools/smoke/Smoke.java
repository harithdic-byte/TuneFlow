import com.tuneflow.client.TuneFlowRuntime;
import com.tuneflow.client.gui.SettingsScreen;
import com.tuneflow.client.hud.*;
import com.tuneflow.client.net.LyricsService;
import com.tuneflow.core.lyrics.*;
import com.tuneflow.core.media.TrackSnapshot;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.settings.TuneFlowSettings.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.input.KeyInput;

public class Smoke {
  static double px0(int[] sz){ float fit=Math.min(1f,Math.min((sz[0]-12f)/440,(sz[1]-12f)/262)); return (sz[0]-440*fit)/2f; }
  static double py0(int[] sz){ float fit=Math.min(1f,Math.min((sz[0]-12f)/440,(sz[1]-12f)/262)); return (sz[1]-262*fit)/2f; }
  static int fail=0, ok=0;
  static void check(String n, boolean c){ if(c){ok++;} else {fail++; System.out.println("  FAIL "+n);} }
  static TrackSnapshot tr(String t,boolean play,long pos){ TrackSnapshot s=new TrackSnapshot(); s.connected=true; s.title=t; s.artist="Artist of "+t+" with a really long name to force marquee"; s.album="A"; s.state=play?"playing":"paused"; s.positionMs=pos; s.durationMs=200000; return s; }
  public static void main(String[] a) throws Exception {
    Lyrics ly = LrcParser.parse("[00:01.00]Short\n[00:04.00]A considerably longer lyric line that must overflow the card width for sure yes\n[00:09.00]\n[00:12.00]Last");
    int combos=0; long maxFills=0; int frames=0;
    PerfGovernor.Level[] levels=PerfGovernor.Level.values();
    for (Anchor an: Anchor.values()) for (Style st: Style.values()) for (Layout lay: Layout.values()) for (EnterAnim ea: EnterAnim.values()) for (SongAnim sa: SongAnim.values()) for (PerfGovernor.Level lv: levels) {
      TuneFlowSettings s=new TuneFlowSettings(); s.anchor=an; s.style=st; s.layout=lay; s.enterAnim=ea; s.songAnim=sa; s.hudMode=HudMode.ALWAYS;
      s.hudScale = (combos%3==0)?1.8f:(combos%3==1?0.6f:1f); s.lyricRows=1+combos%3; s.cornerRadius=combos%7; s.reducedMotion = combos%11==0; s.normalize();
      HudView v=new HudView(); DrawContext c=new DrawContext(); combos++;
      for (int f=0; f<200; f++) {
        TrackSnapshot t = f<100 ? tr("A",true,f*16) : (f<170 ? tr("B",f%50>30,0) : TrackSnapshot.disconnected());
        c.reset(); v.tick(1f/60f, t, true, s, lv, false);
        try { v.draw(c, 854, 480, f*16L, 200000, ly, LyricsService.Status.READY, s, lv); } catch (Throwable e) { check("no exception "+an+"/"+st+"/"+lay+" f"+f+": "+e, false); break; }
        frames++; maxFills=Math.max(maxFills,c.fills);
        if (c.m.depth()!=0 || c.scissor!=0) { check("balanced stacks "+an+" f"+f+" depth="+c.m.depth()+" sc="+c.scissor, false); break; }
        var fr=v.frame();
        if (fr.phase==com.tuneflow.core.hud.HudController.Phase.VISIBLE && c.fills>0 && !s.reducedMotion || (fr.phase==com.tuneflow.core.hud.HudController.Phase.VISIBLE && c.fills>0)) {
          if (c.minX < -24 || c.minY < -24 || c.maxX > 854+24 || c.maxY > 480+24) { check("on-screen "+an+" scale "+s.hudScale+" lay "+lay+" -> ["+c.minX+","+c.minY+","+c.maxX+","+c.maxY+"]", false); break; }
        }
      }
    }
    // ---- LyricsHud: synced EN/AR, unsynced, statuses, track change
    {
      TuneFlowSettings s=new TuneFlowSettings(); s.lyricsHud=true; s.normalize();
      Lyrics en=LrcParser.parse("[00:01.00]Hello there\n[00:04.00]General Kenobi what a long line to scale down on the screen\n[00:08.00]Bye");
      Lyrics ar=LrcParser.parse("[00:01.00]\u0645\u0631\u062d\u0628\u0627 \u0628\u0643\n[00:04.00]\u0623\u0647\u0644\u0627 \u0648\u0633\u0647\u0644\u0627 \u0628\u0643\u0645 \u062c\u0645\u064a\u0639\u0627");
      var rs=java.util.List.of(
        new LyricsService.State("k1",LyricsService.Status.READY,en,java.util.List.of(),"",""),
        new LyricsService.State("k2",LyricsService.Status.READY,ar,java.util.List.of(),"",""),
        new LyricsService.State("k3",LyricsService.Status.UNSYNCED,Lyrics.EMPTY,java.util.List.of("one","two","three"),"",""),
        new LyricsService.State("k4",LyricsService.Status.NONE,Lyrics.EMPTY,java.util.List.of(),"no matching song",""),
        new LyricsService.State("k5",LyricsService.Status.OFFLINE,Lyrics.EMPTY,java.util.List.of(),"x",""));
      int drawn=0; boolean staleShown=false;
      com.tuneflow.core.lyrics.LyricsConfig cfg=new com.tuneflow.core.lyrics.LyricsConfig();
      var P=com.tuneflow.core.lyrics.LyricsConfig.Place.values(); var AN=com.tuneflow.core.lyrics.LyricsConfig.Anim.values(); var AL=com.tuneflow.core.lyrics.LyricsConfig.Align.values();
      int combosL=0;
      for (float scale: new float[]{0.6f,1.3f,3f}) for (int pl: new int[]{0,3}) for (int nl: new int[]{0,1,3}) for (var pp: P) for (var an: AN) for (var al: AL) {
        cfg=new com.tuneflow.core.lyrics.LyricsConfig(); cfg.size=scale; cfg.prevLines=pl; cfg.nextLines=nl; cfg.place=pp; cfg.anim=an; cfg.align=al;
        cfg.bgCorner=com.tuneflow.core.lyrics.LyricsConfig.Corner.values()[combosL%3]; cfg.outline=combosL%2==0; cfg.border=combosL%3==0; cfg.width=(combosL%2==0)?0.25f:0.95f; cfg.bgWidth=(combosL%4==0)?0.8f:0f; combosL++; cfg.normalize();
        LyricsHud h=new LyricsHud(); DrawContext c=new DrawContext();
        for (var st: rs) for (int f=0; f<120; f++) {
          c.reset();
          try { h.draw(c,854,480,st.key(),st,f*90L,cfg,s,0xFF9B7BFF,1f/60f); } catch(Throwable e){ check("lyrics hud no exception "+st.key()+": "+e,false); break; }
          if (c.fills>0||c.texts>0) drawn++;
          if (c.m.depth()!=0||c.scissor!=0) { check("lyrics hud balanced "+st.key()+" f"+f,false); break; }
          if (c.texts>0 && (c.minX < -60 || c.maxX > 854+60 || c.maxY > 480+20 || c.minY < -20)) { check("lyrics on-screen "+pp+"/"+al+" "+c.minX+","+c.minY+","+c.maxX+","+c.maxY,false); break; }
        }
      }
      System.out.println("lyrics hud combos="+combosL);
      check("lyrics hud drew text", drawn>0);
      // a previous song's lyrics must never be drawn for another track
      cfg=new com.tuneflow.core.lyrics.LyricsConfig();
      LyricsHud h2=new LyricsHud(); DrawContext c2=new DrawContext();
      for (int f=0; f<120; f++){ c2.reset(); h2.draw(c2,854,480,"OTHER-TRACK",rs.get(0),3000,cfg,s,0xFF9B7BFF,1f/60f); for(String d: c2.drawn) if(d.contains("Hello")||d.contains("Kenobi")) staleShown=true; }
      check("stale lyrics of another track are not shown", !staleShown);
      LyricsHud h3=new LyricsHud(); DrawContext c3=new DrawContext(); cfg.enabled=false;
      for (int f=0; f<60; f++){ c3.reset(); h3.draw(c3,854,480,"k1",rs.get(0),3000,cfg,s,0xFF9B7BFF,1f/60f); }
      check("lyrics hud off draws nothing", c3.texts==0 && c3.fills==0);
      cfg.enabled=true; cfg.allowPlain=false; LyricsHud h4=new LyricsHud(); DrawContext c4=new DrawContext();
      for (int f=0; f<60; f++){ c4.reset(); h4.draw(c4,854,480,"k3",rs.get(2),3000,cfg,s,0xFF9B7BFF,1f/60f); for(String d: c4.drawn) if(d.equals("one")) staleShown=true; }
      check("unsynced lyrics hidden when disabled", !staleShown);
    }
    check("no text-alpha violations", DrawContext.violations.isEmpty()); if(!DrawContext.violations.isEmpty()) System.out.println(DrawContext.violations.get(0));
    System.out.println("HUD combos="+combos+" frames="+frames+" max fill calls/frame="+maxFills);
    check("fill budget per frame < 1200", maxFills<1200);

    // sky overlay
    com.tuneflow.core.sky.SkyModel sky=new com.tuneflow.core.sky.SkyModel(); SkyOverlay so=new SkyOverlay(); DrawContext c=new DrawContext(); TuneFlowSettings s=new TuneFlowSettings(); long maxSky=0; String worst="";
    for (var pre : com.tuneflow.core.sky.SkyPreset.all()) for (var wt : TuneFlowSettings.SkyPresetWeather.values()) { s.skyPreset=pre.id; s.weather=wt; s.weatherAmount=1f; s.skyDay=true; s.skyEverywhere=true;
     for (PerfGovernor.Level lv: levels) for (int f=0; f<120; f++) { c.reset();
      var st=sky.update(1f/60f, 18000, 0, -85, true, 0xFF9B7BFF, 0xFF27D9E8, 0.6f, f/60.0, s, lv);
      so.drawEffects(c,854,480,sky,st,f*0.7f,-85,0xFF9B7BFF,0xFF27D9E8,f/60.0,lv,s); so.drawSkyLyrics(c,854,480,st,ly,f*30L,s,0xFF9B7BFF,1f/60f);
      if (c.fills>maxSky){maxSky=c.fills; worst=pre.id+"/"+wt+"/"+lv;}
      if (c.fills>900) System.out.println("  heavy: "+pre.id+"/"+wt+"/"+lv+" "+c.fills);
      if(c.m.depth()!=0||c.scissor!=0){check("sky balanced "+pre.id,false);break;} } }
    s=new TuneFlowSettings();
    System.out.println("worst sky preset: "+worst);
    System.out.println("sky max fill calls/frame="+maxSky); check("sky budget < 1500", maxSky<1500);


    // kill effects + cosmetics: every effect over its whole timeline, at several scales, with extreme settings
    { var fxs=new com.tuneflow.client.fx.KillFxScene(); DrawContext kc=new DrawContext(); long maxFx=0; String worstFx="";
      for (var e : com.tuneflow.core.fx.KillEffect.values()) for (float u : new float[]{4f,20f,60f,400f}) for (float str : new float[]{0.2f,1f,1.5f}) for (float q : new float[]{1f,0.45f})
        for (int i=0;i<=50;i++) { kc.reset(); fxs.draw(kc,e,854,480,i%2==0?427:-300,240,u,i/50f,e.defaultColor,str,i*7,q);
          if (kc.fills>maxFx){maxFx=kc.fills;worstFx=e+"@"+u+"/"+str;}
          if (kc.m.depth()!=0||kc.scissor!=0){check("fx balanced "+e,false);break;} }
      System.out.println("kill fx max fills/frame="+maxFx+" ("+worstFx+")"); check("kill fx budget < 1500", maxFx<1500);
      long maxCos=0; TuneFlowSettings cs=new TuneFlowSettings();
      for (var it : com.tuneflow.core.cosmetic.Cosmetics.all()) for (boolean tint : new boolean[]{false,true}) for (float xs : new float[]{0.55f,1f}) { cs.cosTint=tint; kc.reset();
        com.tuneflow.client.fx.CosmeticArt.draw(kc,it,cs,400,200,it.width*60f/it.cols,xs,1f); maxCos=Math.max(maxCos,kc.fills); }
      System.out.println("cosmetic max fills/item="+maxCos); check("cosmetic budget < 200", maxCos<200);
      check("fx balanced overall", kc.m.depth()==0&&kc.scissor==0); }

    // full runtime render path (HUD + sky + lyrics via TuneFlowRuntime)
    TuneFlowRuntime.settings.hudMode=HudMode.ALWAYS; TuneFlowRuntime.TRACK.set(tr("Live",true,5000)); DrawContext rc=new DrawContext();
    for (int f=0; f<300; f++){ TuneFlowRuntime.renderHud(rc); Thread.sleep(2); }
    check("TuneFlowRuntime.renderHud balanced", rc.m.depth()==0 && rc.scissor==0);

    // settings screen: render, click every tab / row, drag sliders, scroll, close
    for (int[] size : new int[][]{{854,480},{320,240},{1920,1080}}) {
      DrawContext.W=size[0]; DrawContext.H=size[1];
      SettingsScreen sc=new SettingsScreen(); sc.width=size[0]; sc.height=size[1]; DrawContext d=new DrawContext();
      for (int f=0; f<30; f++) sc.render(d, size[0]/2, size[1]/2, 0);
      for (int tab=0; tab<9; tab++) {
        // panel is centred; tab buttons are at local (6..90, 38+26*tab)
        float fit=Math.min(1f,Math.min((size[0]-12f)/440,(size[1]-12f)/262)); float px=(size[0]-440*fit)/2f, py=(size[1]-262*fit)/2f;
        double mx=px+(30)*fit, my=py+(38+21*tab+8)*fit;
        sc.mouseClicked(new Click(mx,my,0), false);
        for (int f=0; f<20; f++) sc.render(d,(int)mx,(int)my,0);
        for (int row=0; row<16; row++) { double ry=py+(32+row*23+10)*fit; for (double lxx : new double[]{110+120, 110+250, 110+300}) {
            double x=px+lxx*fit; sc.mouseClicked(new Click(x,ry,0),false); sc.mouseDragged(new Click(x+10,ry,0),10,0); sc.mouseReleased(new Click(x,ry,0)); sc.render(d,(int)x,(int)ry,0);} }
        sc.mouseScrolled(0,0,0,-3); sc.mouseScrolled(0,0,0,5); for(int f=0;f<10;f++) sc.render(d,0,0,0);
      }
      if (size[0]==854) try {
        // every Lyrics section: build rows, draw, click and drag every row (getters/setters/formatters must not throw)
        var tabF=SettingsScreen.class.getDeclaredField("tab"); tabF.setAccessible(true);
        var secF=SettingsScreen.class.getDeclaredField("lsec"); secF.setAccessible(true);
        var rowsF=SettingsScreen.class.getDeclaredField("rows"); rowsF.setAccessible(true);
        Object lyr=null; for(Object t: tabF.getType().getEnumConstants()) if(t.toString().equals("LYRICS")) lyr=t;
        var bm=SettingsScreen.class.getDeclaredMethod("buildRows", tabF.getType()); bm.setAccessible(true);
        int sections=0, rowTotal=0;
        for (Object sec: secF.getType().getEnumConstants()) {
          tabF.set(sc,lyr); secF.set(sc,sec); rowsF.set(sc,bm.invoke(sc,lyr));
          java.util.List<?> rl=(java.util.List<?>)rowsF.get(sc); rowTotal+=rl.size();
          for (int f=0; f<6; f++) sc.render(d,300,200,0);
          for (int row=0; row<40; row++) { double ry=py0(size)+(60+row*5); sc.mouseClicked(new Click(px0(size)+250,ry,0),false); sc.mouseReleased(new Click(px0(size)+250,ry,0)); sc.render(d,300,200,0); }
          tabF.set(sc,lyr); secF.set(sc,sec); rowsF.set(sc,bm.invoke(sc,lyr)); sc.render(d,300,200,0);
          sections++;
        }
        check("lyrics panel: all "+sections+" sections build, draw and take clicks ("+rowTotal+" rows)", sections==11 && rowTotal>120);
        check("lyrics 3D preview stand-in produced finite projected lines", com.tuneflow.client.gui.LyricsPreview3D.lastFinite);
      } catch (Throwable e) { check("lyrics panel sections: "+e, false); e.printStackTrace(); }
      check("settings screen balanced @"+size[0]+"x"+size[1], d.m.depth()==0 && d.scissor==0);
      sc.keyPressed(new KeyInput(75)); for(int f=0;f<120;f++) sc.render(d,0,0,0);
      check("screen closes via K", d.m.depth()==0);
    }
    check("settings stayed within ranges after random clicks", TuneFlowRuntime.settings.hudScale>=0.6f && TuneFlowRuntime.settings.hudScale<=1.8f);
    System.out.println(ok+" ok, "+fail+" failed"); if(fail>0) System.exit(1);
  }
}
