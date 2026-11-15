package com.example.anime.player;

import android.util.Log;
import android.webkit.WebView;

import androidx.annotation.Nullable;

import com.example.anime.utils.PlaybackConstants;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Proveedor de scripts JavaScript, reglas de AdBlocker y estilos CSS para el reproductor WebView.
 * Desacoplado de EpisodeDetailActivity para modularizar el ciclo de vida y evitar un God Object.
 */
public class WebPlayerScriptProvider {

    private static final String TAG = "WebPlayerScriptProvider";

    public static final Set<String> ALLOWED_DOMAINS = new HashSet<>(Arrays.asList(
            "jkanime.net", "jkplayers.com", "jkdesa.com", "jkdesu.com",
            "cdn.jkanime.net", "static.jkanime.net", "img.jkanime.net",
            "playmudos.com",
            "animev1.com",
            "animeav1.com",
            "uns.bio", "upnshare.com", "byselapuix.com", "n1mwq.org", "jamesbornmain.com", "zilla-networks.com", "player.zilla-networks.com", "pixeldrain.com",
            
            "latinoyt.com", "burstcloud.co", "burstcloud.net",
            "sfastwish.com", "streamwish.com", "wishembed.com", "strwish.com",
            "strwishs.com", "wishfast.top", "embedwish.com", "awish.pro",
            "dwish.pro", "flaswish.com", "hlswish.com",
            "voe.sx", "voe.to", "voe.la", "voe.pm", "voe.de", "voex.net",
            "jeremyparticipantanything.com", "reputationscauseracially.com", "kennethwillsonslowly.com",
            "robertwholesalecarrier.com", "donaldthereforefrequently.com", "albertislandsconsequences.com",
            "tuktuk.online", "20demcar.com", "yugote.com",
            "vidhide.com", "vidhidepro.com", "vidhideplus.com",
            "filemoon.sx", "filemoon.to", "filemoon.in", "filemoon.link", "moonplayer.com",
            "f75s.com", "f75.xyz",
            "mixdrop.co", "mixdrop.to", "mixdrop.sx", "mixdrop.club", "mixdroop.co", "mixdrp.co",
            "mp4upload.com",
            "streamtape.com", "strtape.cloud", "stape.fun", "strtpe.link", "tapecontent.net", "tapewithadblock.org",
            "doodstream.com", "dood.watch", "dood.to", "dood.so", "dood.la", "dood.cx", "dood.sh", "dood.pm", "dood.wf", "ds2play.com", "doods.pro", "dooood.com",
            "mega.nz", "mega.co.nz", "mega.io", "ok.ru",
            "vidguard.to", "vgfplay.com", "v6embed.xyz",
            "yourupload.com", "sendvid.com", "uqload.co", "uqload.to", "wolfstream.tv", "upstream.to",
            "fembed.com", "femax20.com", "feurl.com",
            "jwpcdn.com", "jwplatform.com", "p.jwpcdn.com",
            "cdn.plyr.io",
            "googleapis.com", "gstatic.com", "cloudflare.com",
            "cdnjs.cloudflare.com",
            "cdn.jsdelivr.net",
            "unpkg.com"
    ));

    public static final Set<String> BLOCKED_AD_DOMAINS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "pagead2.googlesyndication.com",
            "imasdk.googleapis.com", "phruk.org", "ads-twitter.com",
            "popads.net", "popcash.net", "propellerads.com",
            "adsterra.com", "exoclick.com", "juicyads.com",
            "clickadu.com", "onclkds.com", "adcash.com",
            "monetag.com", "hilltopads.net", "hilltopads.com",
            "highperformancegate.com", "highcpmgate.com", "effectiveratecpm.com",
            "deloplen.com", "galaksion.com", "rollerads.com", "richpush.co",
            "onclickalgo.com", "onclickperformance.com", "cootlogu.net",
            "alwingulla.com", "admaven.com", "ad-maven.com",
            "tsyndicate.com", "trafficstars.com", "vlitag.com",
            "a-ads.com", "adtrue.com", "bidvertiser.com", "revenuehits.com", "yllix.com",
            "delivery-node.com", "m2pub.com", "exdynsrv.com", "ptengine.com", "histats.com",
            "popmyads.com", "adlightning.com", "clckr.com", "adsco.re", "adkernel.com",
            "trafficjunky.com", "adspirit.de", "adnxs.com", "criteo.com", "outbrain.com", "taboola.com",
            "shorte.st", "linkvertise.com", "adf.ly"
    ));

    public static boolean isDomainAllowed(@Nullable String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        if (ALLOWED_DOMAINS.contains(h)) return true;
        for (String a : ALLOWED_DOMAINS) {
            if (h.endsWith("." + a)) return true;
        }
        return false;
    }

    public static boolean isAdDomain(@Nullable String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase();
        if (BLOCKED_AD_DOMAINS.contains(h)) return true;
        for (String d : BLOCKED_AD_DOMAINS) {
            if (h.equals(d) || h.endsWith("." + d)) return true;
        }
        return false;
    }

    public static boolean isHardAdUrl(@Nullable String lower) {
        if (lower == null || lower.isEmpty()) return false;
        return lower.contains("popunder") || lower.contains("popads") || lower.contains("popcash") ||
                lower.contains("adsterra") || lower.contains("clickadu") || lower.contains("propellerads") ||
                lower.contains("monetag") || lower.contains("hilltopads") || lower.contains("highperformancegate") ||
                lower.contains("highcpmgate") || lower.contains("exoclick") || lower.contains("juicyads") ||
                lower.contains("adcash") || lower.contains("onclkds") || lower.contains("deloplen") ||
                lower.contains("galaksion") || lower.contains("rollerads") || lower.contains("cootlogu") ||
                lower.contains("alwingulla") || lower.contains("admaven") || lower.contains("ad-maven") ||
                lower.contains("doubleclick") || lower.contains("googlesyndication") ||
                lower.contains("googleadservices") || lower.contains("vast.xml") ||
                lower.contains("imasdk.googleapis.com") || lower.contains("ima3.js") || lower.contains("phruk.org") ||
                lower.contains("delivery-node") || lower.contains("m2pub") || lower.contains("exdynsrv") ||
                lower.contains("popmyads") || lower.contains("clckr") || lower.contains("adsco.re") ||
                lower.contains("prebid") || lower.contains("adservice.google") ||
                lower.contains("/ads.js") || lower.contains("/ad.js") || lower.contains("/advert") ||
                lower.contains("banner.js");
    }

    public static boolean isFileMoonLikeHost(@Nullable String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase();
        return h.contains("filemoon") || h.contains("moonplayer") || h.contains("f75s.com");
    }

    public static void injectJKAnimePopupBlockOnly(@Nullable WebView view) {
        if (view == null) return;
        String js = "(function(){try{window.open=function(){return null;};window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};document.addEventListener('click',function(e){var t=e.target;if(!t) return;var a=t.closest?t.closest('a'):null;if(a){var h=(a.getAttribute('href')||'').toLowerCase();if(h.includes('casino')||h.includes('bet')||h.includes('click')||h.includes('track')||h.includes('popads')){e.preventDefault();e.stopPropagation();return;}}},true);setTimeout(function(){try{document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');try{var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}});}catch(e){}},800);setTimeout(function(){try{document.querySelectorAll('video').forEach(function(v){try{var p=v.play();if(p&&p.catch){p.catch(function(){});}}catch(e){}});}catch(e){}},2000);}catch(e){}})();";
        view.evaluateJavascript(js, null);
    }

    public static void injectAggressiveAdBlock(@Nullable WebView view, @Nullable String pageUrl) {
        String lowerUrl = pageUrl == null ? "" : pageUrl.toLowerCase();
        boolean isJKDirect = lowerUrl.contains("jkanime.net") || lowerUrl.contains("jkdesu.com")
                || lowerUrl.contains("jkdesa.com") || lowerUrl.contains("jkplayers.com")
                || lowerUrl.contains("playmudos.com");
        injectAggressiveAdBlock(view, pageUrl, isJKDirect);
    }

    public static void injectAggressiveAdBlock(@Nullable WebView view, @Nullable String pageUrl, boolean isJKAnimeDirect) {
        if (view == null) return;
        String lowerUrl = pageUrl == null ? "" : pageUrl.toLowerCase();
        boolean fileMoonLike = lowerUrl.contains("filemoon") || lowerUrl.contains("moonplayer") || lowerUrl.contains("f75s.com");
        if (isJKAnimeDirect) return;

        String badKeywords = fileMoonLike
                ? "['doubleclick','googlesyndication','googleadservices','adservice','adsterra','popads','popcash','clickadu','onclk','popunder','casino','bet','slot']"
                : "['doubleclick','googlesyndication','googleadservices','adservice','adsterra','popads','popcash','clickadu','onclk','popunder','banner','redirect','track','casino','bet','slot']";

        String js = "(function(){try{var bad=" + badKeywords + ";function isBad(u){if(!u)return false;u=(u+'').toLowerCase();for(var i=0;i<bad.length;i++){if(u.indexOf(bad[i])>=0)return true;}return false;}window.open=function(){return null;};try{Object.defineProperty(window,'open',{value:function(){return null;},writable:false,configurable:false});}catch(e){}document.querySelectorAll('a[target=\\\"_blank\\\"]').forEach(function(a){a.removeAttribute('target');});function stopEvt(e){var t=e.target;var a=t&&t.closest?t.closest('a,button,[onclick],[data-href],[data-url]'):null;var href='';var oc='';if(a){href=(a.getAttribute('href')||a.getAttribute('data-href')||a.getAttribute('data-url')||'');oc=(a.getAttribute('onclick')||'');}var cls=((a&&a.className)||'')+'';if(isBad(href)||isBad(oc)||isBad(cls)){e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();return false;}}document.addEventListener('click',stopEvt,true);document.addEventListener('touchstart',stopEvt,true);document.addEventListener('mousedown',stopEvt,true);var sel='iframe[src*=\\\"ad\\\"],iframe[src*=\\\"doubleclick\\\"],iframe[src*=\\\"googlesyndication\\\"],iframe[src*=\\\"pop\\\"],.voe-ad,#voe-ad,[class*=\\\"voe-ad\\\"],[id*=\\\"voe-ad\\\"],.ad_container,.ad-container,[class*=\\\"ad-banner\\\"],[class*=\\\"banner-container\\\"],[class*=\\\"adsbox\\\"],[class*=\\\"ad-box\\\"],[id*=\\\"banner\\\"],[id*=\\\"ad-box\\\"],[id*=\\\"ad_container\\\"],[id*=\\\"ad-banner\\\"],[id=\\\"ad\\\"],[id=\\\"ads\\\"],[id=\\\"overlayads\\\"],.jw-ad,.jw-ad-container,.jw-ad-break,.jw-advertising,.jw-plugin-advertising,.jw-ad-ui,.jw-ad-topbar,.jw-skip';function kill(){try{document.querySelectorAll(sel).forEach(function(el){if(el&&(el.tagName==='VIDEO'||el.querySelector('video')||el.querySelector('iframe[src*=\\\"f75s\\\"]')||el.querySelector('media-player'))){return;}try{el.remove();}catch(e){}});}catch(e){}try{if(typeof jwplayer!=='undefined'){try{var jw=jwplayer();if(jw&&typeof jw.pauseAd==='function')jw.pauseAd();if(jw&&typeof jw.skipAd==='function')jw.skipAd();}catch(e){}}}catch(e){}try{document.querySelectorAll('a').forEach(function(a){var h=(a.getAttribute('href')||'');if(isBad(h)){a.removeAttribute('href');a.style.pointerEvents='none';}});}catch(e){}}kill();if(!window.__adblkIv){var __adblkCnt=0;window.__adblkIv=setInterval(function(){kill();__adblkCnt++;if(__adblkCnt>=18){clearInterval(window.__adblkIv);window.__adblkIv=null;}},1200);}if(!window.__adblkObs){var _adT=0;window.__adblkObs=new MutationObserver(function(){var n=Date.now();if(n-_adT<800)return;_adT=n;kill();});window.__adblkObs.observe(document.documentElement,{subtree:true,childList:true,attributes:true,attributeFilter:['class','style','id','onclick','href']});}}catch(e){}})();";

        view.evaluateJavascript(js, null);
    }

    public static void injectJavaScriptToKillMessages(@Nullable WebView view) {
        if (view == null) return;
        String css = ".spin,.spin *,.spin-hidden,[class*=\"spin\"],img.icon,img[class*=\"icon\"],#jw-loader,#jw-loader *,.guestMode,.guestMode *,#a .jw-display-icon-container,#a .jw-display-icon-container *,#a .jw-display,#a .jw-display *,#a .jw-controls,#a .jw-controls *,.jw-controlbar,.jw-controls,.jw-controls *,.jw-display-icon-container,.jw-display-icon-display,.jw-icon-display,.jw-display,.jw-button-container,.jw-nextup-container,.jw-logo,.jw-title,.jw-captions,.jw-overlays,.jw-preview,.jw-preview *,.jw-state-paused .jw-display-icon-container,.jw-state-paused .jw-display-icon-display,.jw-state-idle .jw-display-icon-container,.jw-state-buffering .jw-display-icon-container,.jw-flag-user-inactive .jw-display-icon-container,.jw-flag-user-active .jw-display-icon-container,.vjs-control-bar,.vjs-loading-spinner,.vjs-error-display,.vjs-modal-dialog,.vjs-menu,.vjs-text-track-display,.vjs-poster,.plyr__controls,.plyr__control,.plyr__control--overlaid,.plyr__menu,.plyr__progress,.plyr__volume,.plyr--full-ui .plyr__controls,.plyr__captions,.plyr__tooltip,.fp-controls,.fp-ui,.fp-bar,.controlBar,.control-bar,.player-controls,.video-controls,.media-controls,.volume-control,.fullscreen-btn,.bottom-controls,.top-controls,.control-panel,.dplayer-mobile-play,.dplayer-pause-icon,.dplayer-play-icon,.dplayer-controller,media-control,media-controls,media-time,media-volume-range,media-mute-button,vds-controls,[class*=\"jw-display\"],[class*=\"display-icon\"],video::-webkit-media-controls,video::-webkit-media-controls-panel,video::-webkit-media-controls-timeline,video::-webkit-media-controls-current-time-display,video::-webkit-media-controls-time-remaining-display,video::-webkit-media-controls-mute-button,video::-webkit-media-controls-volume-slider,video::-webkit-media-controls-fullscreen-button{display:none!important;visibility:hidden!important;opacity:0!important;pointer-events:none!important;height:0!important;max-height:0!important;width:0!important;max-width:0!important;overflow:hidden!important;transform:translateY(100%)!important;}video{object-fit:contain!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;}html,body{overflow:hidden!important;background:#000!important;}";

        String escapedCss = css.replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"");

        String js = "(function(){try{window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};var s=document.getElementById('kcs_v2');if(!s){s=document.createElement('style');s.id='kcs_v2';s.textContent='" + escapedCss + "';document.head.appendChild(s);}function k(){try{if(typeof jwplayer!=='undefined'){try{jwplayer().setControls(false);}catch(e){}try{if(jwplayer.getInstances){jwplayer.getInstances().forEach(function(inst){try{inst.setControls(false);}catch(e){}});}}catch(e){}}}catch(e){}document.querySelectorAll('.spin,[class*=\"spin\"],img.icon,#jw-loader,.guestMode,.jw-display-icon-container,.jw-display-icon-display,.jw-controls,.jw-controlbar').forEach(function(el){el.style.setProperty('display','none','important');el.style.setProperty('visibility','hidden','important');el.style.setProperty('opacity','0','important');el.style.setProperty('pointer-events','none','important');});document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');v.controls=false;});document.querySelectorAll('body>*').forEach(function(el){if(['SCRIPT','STYLE','VIDEO','IFRAME','MEDIA-PLAYER','MEDIA-PROVIDER'].indexOf(el.tagName)>=0)return;if(el.querySelector('video')||el.querySelector('iframe')||el.querySelector('media-player'))return;var c=window.getComputedStyle(el),b=c.backgroundColor||'';if((c.position==='fixed'||c.position==='absolute')&&parseInt(c.zIndex||0)>10&&(b==='rgb(0, 0, 0)'||b.startsWith('rgba(0, 0, 0')||b.startsWith('rgba(0,0,0')||parseInt(c.zIndex||0)>999)){el.style.display='none!important';el.style.visibility='hidden';}});document.querySelectorAll('[class*=overlay],[class*=control],[class*=Control],[class*=toolbar],[class*=Toolbar],[class*=display-icon],[class*=jw-display]').forEach(function(el){if(el.tagName==='VIDEO'||el.tagName==='IFRAME'||el.tagName==='MEDIA-PLAYER'||el.tagName==='MEDIA-PROVIDER')return;if(el.querySelector('video')||el.querySelector('iframe')||el.querySelector('media-player'))return;var c=window.getComputedStyle(el);if(c.position==='fixed'||c.position==='absolute'||c.display!=='none'){el.style.setProperty('display','none','important');el.style.setProperty('visibility','hidden','important');el.style.setProperty('opacity','0','important');el.style.setProperty('pointer-events','none','important');}});document.querySelectorAll('video,iframe,media-player').forEach(function(v){var p=v.parentElement;while(p&&p!==document.body&&p!==document.documentElement){var cs=window.getComputedStyle(p);if(cs.display==='none'||cs.visibility==='hidden'||cs.opacity==='0'||parseInt(cs.height)===0){p.style.setProperty('display','block','important');p.style.setProperty('visibility','visible','important');p.style.setProperty('opacity','1','important');p.style.setProperty('height','auto','important');p.style.setProperty('max-height','none','important');p.style.setProperty('overflow','visible','important');p.style.setProperty('transform','none','important');}p=p.parentElement;}});if(!document.getElementById('kcs_v2')){var s2=document.createElement('style');s2.id='kcs_v2';s2.textContent='" + escapedCss + "';document.head.appendChild(s2);}}k();if(!window._obsKcs){var _kT=0;window._obsKcs=new MutationObserver(function(muts){var needK=false;for(var i=0;i<muts.length;i++){var m=muts[i];if(m.addedNodes.length>0)needK=true;if(m.type==='attributes'&&m.attributeName==='controls'&&m.target.tagName==='VIDEO'){m.target.removeAttribute('controls');m.target.controls=false;}}if(needK){var n=Date.now();if(n-_kT>=800){_kT=n;k();}}});window._obsKcs.observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['controls','class','style','hidden']});}if(!window._ivKcs){var cnt=0;window._ivKcs=setInterval(function(){k();cnt++;if(cnt>=8){clearInterval(window._ivKcs);window._ivKcs=null;}},2500);}}catch(e){console.log('kcs err:',e);}})();";

        view.evaluateJavascript(js, null);
    }

    public static void injectByseEmbedMode(@Nullable WebView view) {
        if (view == null) return;
        String js = "(function(){try{" +
                "if(document.documentElement&&!document.documentElement.classList.contains('video-embed-mode')){document.documentElement.classList.add('video-embed-mode');}" +
                "if(document.body&&!document.body.classList.contains('video-embed-mode')){document.body.classList.add('video-embed-mode');}" +
                "var st=document.getElementById('__byse_embed_fix');if(!st){st=document.createElement('style');st.id='__byse_embed_fix';document.head.appendChild(st);}" +
                "st.textContent='html,body,#root{margin:0!important;padding:0!important;width:100%!important;height:100%!important;overflow:hidden!important;background:#000!important;}iframe{width:100%!important;height:100%!important;border:none!important;}';" +
                "function fixIframes(){document.querySelectorAll('iframe').forEach(function(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay')){ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');}});}fixIframes();" +
                "if(!window.__byseObs){window.__byseObs=new MutationObserver(fixIframes);window.__byseObs.observe(document.documentElement,{childList:true,subtree:true});}" +
                "function unlockGateAndPlay(){" +
                "  var gateBtns=document.querySelectorAll('.captcha-gate__play,.captcha-gate button,button[class*=\"captcha\"],[class*=\"captcha-gate\"] button');" +
                "  gateBtns.forEach(function(gb){try{gb.click();}catch(e){}try{gb.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));}catch(e){}});" +
                "  if(typeof jwplayer!=='undefined'){try{var jw=jwplayer();if(jw&&typeof jw.play==='function'){jw.setMute(false);jw.play(true);}}catch(e){}}" +
                "  document.querySelectorAll('video').forEach(function(v){try{v.muted=false;v.defaultMuted=false;v.autoplay=true;var pr=v.play();if(pr&&pr.catch)pr.catch(function(){});}catch(e){}});" +
                "  var pbtns=document.querySelectorAll('.jw-display-icon-display,.jw-display-icon-container,.play,.play-btn,.play-button,[class*=\"play\"],button[title*=\"Play\" i],button[aria-label*=\"Play\" i],.vjs-big-play-button,.dplayer-mobile-play');" +
                "  pbtns.forEach(function(b){try{b.click();}catch(e){}try{b.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));}catch(e){}});" +
                "}" +
                "unlockGateAndPlay();setTimeout(unlockGateAndPlay,200);setTimeout(unlockGateAndPlay,500);setTimeout(unlockGateAndPlay,1000);setTimeout(unlockGateAndPlay,1800);setTimeout(unlockGateAndPlay,2800);" +
                "}catch(e){}})();";
        view.evaluateJavascript(js, null);
    }

    public static void injectServerSpecificStyles(@Nullable WebView view, @Nullable String embedUrl) {
        if (view == null || embedUrl == null) return;
        String lower = embedUrl.toLowerCase();
        if (lower.contains("voe") || lower.contains("jamesbornmain")) {
            String js = "try{var style=document.getElementById('voe_clean_css');if(!style){style=document.createElement('style');style.id='voe_clean_css';document.head.appendChild(style);}" +
                    "style.textContent='video{width:100%!important;height:100%!important;object-fit:contain!important;}.spin,.spin *,.spin-hidden,[class*=\"spin\"],img.icon,#jw-loader,#jw-loader *,.guestMode,.guestMode *,.jw-display-icon-container,.jw-display-icon-container *,.jw-display-icon-display,.jw-icon-display,.jw-display,.jw-controls,.jw-controls *,.jw-controlbar,.jw-controlbar *,[class*=\"banner\"],[id*=\"banner\"],.voe-ad,#voe-ad,[class*=\"voe-ad\"],[id*=\"voe-ad\"],.ad_container,.ad-container,[class*=\"ad-\"],[id*=\"ad-\"],[class*=\"-ad\"],[id*=\"-ad\"],iframe[src*=\"ad\"],iframe[src*=\"pop\"],#overlayads,.overlayads,.jw-ad,.jw-ad-container,.jw-ad-break,.jw-advertising,.jw-plugin-advertising,.jw-ad-ui,.jw-ad-topbar,.jw-skip{display:none!important;visibility:hidden!important;opacity:0!important;pointer-events:none!important;width:0!important;height:0!important;z-index:-9999!important;}';" +
                    "window.google=window.google||{};window.google.ima={AdDisplayContainer:function(){return{initialize:function(){}};},AdsLoader:function(){return{addEventListener:function(){},requestAds:function(){}};},AdsManagerLoadedEvent:{Type:{ADS_MANAGER_LOADED:'ADS_MANAGER_LOADED'}},AdsRequest:function(){},ViewMode:{NORMAL:'NORMAL',FULLSCREEN:'FULLSCREEN'}};" +
                    "function killVoeAds(){if(typeof jwplayer!=='undefined'){try{var jw=jwplayer();if(jw){if(typeof jw.pauseAd==='function')jw.pauseAd();if(typeof jw.skipAd==='function')jw.skipAd();}}catch(e){}}document.querySelectorAll('.jw-ad,.jw-ad-container,.jw-ad-break,.jw-advertising,.jw-ad-ui,.jw-skip,.voe-ad,#voe-ad').forEach(function(el){try{el.remove();}catch(e){}});}killVoeAds();if(!window._voeAdIv){window._voeAdIv=setInterval(killVoeAds,1000);}" +
                    "}catch(e){}";
            view.evaluateJavascript(js, null);
        } else if (lower.contains("mp4upload")) {
            String js = "try{var ad=document.getElementById('overlayads');if(ad)ad.remove();var style=document.getElementById('mp4_clean_css');if(!style){style=document.createElement('style');style.id='mp4_clean_css';document.head.appendChild(style);}style.textContent='#overlayads,.overlayads{display:none!important;pointer-events:none!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}';}catch(e){}";
            view.evaluateJavascript(js, null);
        }
    }

    public static final String SCRIPT_WEB_PROGRESS_MONITOR = buildWebProgressMonitor(false);
    public static final String SCRIPT_WEB_PROGRESS_MONITOR_TRACE = buildWebProgressMonitor(true);

    private static String buildWebProgressMonitor(boolean trace) {
        return
            "(function(){" +
            "try{document.querySelectorAll('.spin,[class*=\"spin\"],img.icon,#jw-loader,.guestMode,.jw-display-icon-container,.jw-display-icon-display,.jw-controls,.jw-controlbar').forEach(function(e){e.style.setProperty('display','none','important');e.style.setProperty('visibility','hidden','important');e.style.setProperty('opacity','0','important');e.style.setProperty('pointer-events','none','important');});}catch(e){}" +
            "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
            "var v=fV(document);" +
            "if(typeof jwplayer!=='undefined'){" +
            "  try{" +
            "    var p=jwplayer();" +
            "    if(p.getMute&&p.getMute()){p.setMute(false);p.setVolume(100);}" +
            "    if(typeof p.setControls==='function')p.setControls(false);" +
            "  }catch(e){}" +
            "}" +
            "if(v){" +
            "  if(v.muted){try{v.muted=false;v.defaultMuted=false;v.removeAttribute('muted');v.volume=1.0;}catch(e){}}" +
            "  var d=(v.duration&&isFinite(v.duration))?v.duration:0;" +
            (trace ? "var ahead=0,q=null;try{var b=v.buffered;for(var i=0;i<b.length;i++){" +
                    "if(b.start(i)<=v.currentTime&&b.end(i)>v.currentTime){ahead=b.end(i)-v.currentTime;break;}}" +
                    "q=v.getVideoPlaybackQuality?v.getVideoPlaybackQuality():null;}catch(e){}" : "") +
            "  return v.currentTime+','+d+','+(v.paused?1:0)" +
            (trace ? "+','+Math.round(ahead*1000)+','+v.readyState+','+(q?q.droppedVideoFrames:-1)" : "") + ";" +
            "}" +
            "if(typeof jwplayer!=='undefined'){try{var p2=jwplayer();return (p2.getPosition?p2.getPosition():0)+','+(p2.getDuration?p2.getDuration():0)+','+(p2.getState&&p2.getState()==='playing'?0:1);}catch(e){}}" +
            "var mp=document.querySelector('media-player');" +
            "if(mp){if(mp.muted){try{mp.muted=false;}catch(e){}}return (mp.currentTime||0)+','+(mp.duration||0)+','+(mp.paused?1:0);}" +
            "return '0,0,1';})();";
    }

    public static final String SCRIPT_SYNC_PLAY_PAUSE_ICON =
            "(function(){try{var v=document.querySelector('video');if(!v)return '0';return v.paused?'0':'1';}catch(e){return '0';}})();";

    public static final String SCRIPT_TOGGLE_PLAY_PAUSE =
            "(function(){" +
            "try{" +
            "  document.querySelectorAll('.spin,[class*=\"spin\"],img.icon,#jw-loader,.guestMode,.jw-display-icon-container,.jw-display-icon-display,.jw-controls,.jw-controlbar').forEach(function(el){" +
            "    el.style.setProperty('display','none','important');" +
            "    el.style.setProperty('visibility','hidden','important');" +
            "    el.style.setProperty('opacity','0','important');" +
            "    el.style.setProperty('pointer-events','none','important');" +
            "  });" +
            "}catch(e){}" +
            "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
            "var v=fV(document);" +
            "var isPlayingNow=false;" +
            "var hasJw=false;" +
            "if(typeof jwplayer!=='undefined'){" +
            "  try{" +
            "    var jw=jwplayer();" +
            "    if(jw&&typeof jw.getState==='function'){" +
            "      hasJw=true;" +
            "      var s=jw.getState();" +
            "      if(s==='playing'||s==='buffering')isPlayingNow=true;" +
            "    }" +
            "  }catch(e){}" +
            "}" +
            "if(!hasJw&&v){" +
            "  if(!v.paused&&!v.ended&&v.currentTime>0)isPlayingNow=true;" +
            "}" +
            "var mp=document.querySelector('media-player');" +
            "if(mp&&!mp.paused)isPlayingNow=true;" +
            "var targetPlay=!isPlayingNow;" +
            "if(hasJw){" +
            "  try{" +
            "    var jw=jwplayer();" +
            "    if(typeof jw.setControls==='function')jw.setControls(false);" +
            "    if(targetPlay){" +
            "      jw.setMute(false);jw.setVolume(100);jw.play(true);" +
            "    }else{" +
            "      jw.pause();" +
            "    }" +
            "  }catch(e){}" +
            "}" +
            "if(mp){" +
            "  try{" +
            "    if(targetPlay){mp.muted=false;mp.play();}" +
            "    else{mp.pause();}" +
            "  }catch(e){}" +
            "}" +
            "if(v){" +
            "  try{" +
            "    if(targetPlay){" +
            "      v.muted=false;v.defaultMuted=false;v.removeAttribute('muted');v.volume=1.0;" +
            "      var p=v.play();if(p&&p.catch)p.catch(function(){});" +
            "      try{v.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));}catch(e){}" +
            "    }else{" +
            "      v.pause();" +
            "    }" +
            "  }catch(e){}" +
            "}" +
            "if(targetPlay){" +
            "  try{" +
            "    var pbtns=document.querySelectorAll('#player-button,#player-button-container,.play-btn,.play-button,.play,[class*=\"play-btn\"],[class*=\"play-button\"],media-play-button,vds-play-button,.vds-play-button,.jw-display-icon-display,.vjs-big-play-button,button[title*=\"Play\" i],button[aria-label*=\"Play\" i],button[aria-label*=\"Reproducir\" i]');" +
            "    pbtns.forEach(function(b){try{b.click();}catch(e){}}); " +
            "  }catch(e){}" +
            "}" +
            "try{if(hasJw&&typeof jwplayer().setControls==='function')jwplayer().setControls(false);}catch(e){}" +
            "var cur=(v&&v.currentTime)?v.currentTime:0;" +
            "var dur=(v&&v.duration&&isFinite(v.duration))?v.duration:0;" +
            "if(hasJw){try{var j2=jwplayer();if(j2.getPosition)cur=j2.getPosition();if(j2.getDuration)dur=j2.getDuration();}catch(e){}}" +
            "return cur+','+dur+','+(targetPlay?0:1);" +
            "})()";

    public static String buildSeekRelativeScript(float seconds) {
        return "(function(){var v=document.querySelectorAll('video');if(v.length>0){v[0].currentTime=Math.max(0,Math.min(v[0].duration,v[0].currentTime+" + seconds + "));}})()";
    }

    public static String buildSeekAbsoluteScript(float seconds) {
        return "(function(){var v=document.querySelector('video');if(!v||!v.duration)return '0,0,1';v.currentTime=Math.min(" + seconds + ",v.duration);return v.currentTime+','+v.duration+','+(v.paused?1:0);})()";
    }

    public static final String SCRIPT_REFRESH_TIME_DISPLAY =
            "(function(){var v=document.querySelector('video');if(!v)return '0,0,1';var d=(v.duration&&isFinite(v.duration))?v.duration:0;return v.currentTime+','+d+','+(v.paused?1:0);})();";

    public static final String SCRIPT_VIEWPORT_AND_FULLSCREEN_PROTECTION =
            "(function(){try{window.open=function(){return null;};document.addEventListener('click',function(e){var a=e.target&&e.target.closest?e.target.closest('a'):null;if(!a) return;var h=(a.getAttribute('href')||'').toLowerCase();if(!h) return;if(h.startsWith('javascript:')||h.includes('ad')||h.includes('popup')||h.includes('click')||h.includes('track')||h.includes('redirect')){e.preventDefault();e.stopPropagation();}},true);var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=device-width,initial-scale=1.0,maximum-scale=1.0,minimum-scale=1.0,user-scalable=no';document.documentElement.style.touchAction='none';document.body.style.touchAction='none';document.addEventListener('gesturestart',function(e){e.preventDefault();});document.addEventListener('gesturechange',function(e){e.preventDefault();});document.addEventListener('gestureend',function(e){e.preventDefault();});try{Element.prototype.requestFullscreen=function(){return Promise.reject(new Error('native'));};Element.prototype.webkitRequestFullscreen=function(){return Promise.reject(new Error('native'));};Document.prototype.requestFullscreen=function(){return Promise.reject(new Error('native'));};Document.prototype.webkitRequestFullscreen=function(){return Promise.reject(new Error('native'));};}catch(e){}}catch(e){}})();";

    public static final String SCRIPT_DETECT_DEAD_PAGE =
            "(function(){if(document.querySelector('video, iframe, media-player'))return 'ok';var t=(document.body?document.body.innerText:'').toLowerCase();if(t.indexOf('404 not found')>=0||t.indexOf('file not found')>=0||t.indexOf('file deleted')>=0||t.indexOf('archivo no encontrado')>=0||t.indexOf('video not found')>=0||t.indexOf('has been deleted')>=0||t.indexOf('file was deleted')>=0){return 'dead';}return 'ok';})()";

    public static String buildResumeProgressScript(double savedTime) {
        return "try{var handled=false;if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);if(vjs&&vjs.length>0){vjs.forEach(function(p){try{if(p&&!p.isDisposed()){p.currentTime(" + savedTime + ");p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr.catch)pr.catch(function(){});handled=true;}}catch(e){}});}}if(!handled){var v=document.querySelector('video');if(v){v.currentTime=" + savedTime + ";v.muted=true;var p=v.play();if(p&&p.catch){p.catch(function(){});}}}}catch(e){}";
    }

    public static final String SCRIPT_INITIAL_MUTE_AUTOPLAY =
            "try{if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr.catch)pr.catch(function(){});}}catch(e){}});}document.querySelectorAll('video').forEach(function(v){v.muted=true;var p=v.play();if(p&&p.catch){p.catch(function(){});}});}catch(e){}";

    public static final String SCRIPT_CHECK_PLAYING_OR_PAUSED =
            "(function(){var v=document.querySelector('video'); return v ? (v.paused ? 'paused' : 'playing') : 'no-video';})();";

    /** Passive, bounded by the native startup verifier; never sends play() or synthetic gestures. */
    public static final String SCRIPT_WEB_START_FRAME_PROBE =
            "(function(){" +
            "function findVid(root){if(!root)return null;var v=root.querySelector('video');if(v)return v;var all=root.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){var sv=findVid(all[i].shadowRoot);if(sv)return sv;}}return null;}" +
            "var v=findVid(document);if(!v){var mp=document.querySelector('media-player');if(mp)return mp.seeking?'seeking':mp.paused?'ready-paused':'playing,'+(mp.currentTime||0)+',0';return document.querySelector('iframe')?'iframe-ready':'no-video';}" +
            "if(v.error)return 'error';var mark=v.__otakuStartupFrame;" +
            "if(v.seeking){if(mark)mark.time=-1;return 'seeking';}" +
            "if(v.paused||v.ended)return 'ready-paused';if(v.readyState<2)return 'loading';" +
            "var shown=false;if(typeof v.requestVideoFrameCallback==='function'){" +
            " if(!mark){mark={time:-1,pending:false};v.__otakuStartupFrame=mark;}" +
            " shown=mark.time>=0&&Math.abs(mark.time-v.currentTime)<0.75;" +
            " if(!mark.pending){mark.pending=true;v.requestVideoFrameCallback(function(n,m){mark.pending=false;mark.time=m.mediaTime;});}" +
            "}else{var q=v.getVideoPlaybackQuality?v.getVideoPlaybackQuality():null;shown=v.videoWidth>0&&v.videoHeight>0&&((q&&q.totalVideoFrames>0)||v.webkitDecodedFrameCount>0);}" +
            "return 'playing,'+(v.currentTime||0)+','+(shown?1:0);})();";

    public static final String SCRIPT_BOOTSTRAP_AUTOPLAY =
            "(function(){" +
            "function findVid(root){if(!root)return null;var v=root.querySelector('video');if(v)return v;var all=root.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){var sv=findVid(all[i].shadowRoot);if(sv)return sv;}}return null;}" +
            "var v=findVid(document);" +
            "if(!v){" +
            "  var mp=document.querySelector('media-player');" +
            "  if(mp){if(mp.seeking)return 'seeking';try{mp.muted=true;mp.autoplay=true;if(typeof mp.play==='function'){var pr=mp.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}return (mp.paused?'ready-paused':'playing,'+(mp.currentTime||0));}" +
            "  var pb=document.querySelector('#player-button,#player-button-container');if(pb){try{pb.click();}catch(e){}return 'loading';}" +
            "  var ifr=document.querySelector('iframe[src*=\"f75s\"],iframe[src*=\"filemoon\"],iframe[src*=\"jw\"],iframe[src*=\"n1mwq\"],iframe');" +
            "  if(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay'))ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');return 'iframe-ready';}" +
            "  return 'no-video';" +
            "}" +
            "if(v.error)return 'error';" +
            "if(v.seeking)return 'seeking';" +
            "try{" +
            "  v.autoplay=true;v.playsInline=true;v.setAttribute('playsinline','');" +
            "  if(v.paused){" +
            "    v.muted=true;v.defaultMuted=true;v.setAttribute('muted','');" +
            "    if(typeof videojs!=='undefined'){try{var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()&&p.paused()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}}); }catch(e){} }" +
            "    var p=v.play();if(p&&p['catch']){p['catch'](function(){});}" +
            "  }" +
            "}catch(e){}" +
            "if(v.readyState>=2){return (v.paused||v.ended?'ready-paused':'playing,'+(v.currentTime||0));}" +
            "if(v.currentSrc||v.src){return 'loading';}" +
            "return 'no-src';" +
            "})();";

    public static final String SCRIPT_JKANIME_AUTOPLAY =
            "(function(){try{if(typeof jwplayer!=='undefined'){try{var p=jwplayer();if(p&&typeof p.play==='function'){p.play(true);return 'jwplayer-play';}}catch(e){}try{var instances=jwplayer.getInstances?jwplayer.getInstances():[];if(instances&&instances.length>0){instances[0].play(true);return 'jwplayer-instance-play';}}catch(e){}}if(typeof videojs!=='undefined'){try{var players=Object.keys(videojs.players||{});if(players.length>0){videojs.players[players[0]].play();return 'videojs-play';}}catch(e){}}var v=document.querySelector('video');if(v){try{v.muted=false;}catch(e){}try{var p2=v.play();if(p2&&p2['catch']){p2['catch'](function(){});}return 'video-play';}catch(e){}}return 'no-player';}catch(e){return 'error';}})();";

    public static final String SCRIPT_WEB_AUTOPLAY_LOOP =
            "(function(){try{" +
            "try{var ad=document.getElementById('overlayads');if(ad)ad.remove();}catch(e){}" +
            "function triggerEl(el){if(!el)return;try{el.dispatchEvent(new PointerEvent('pointerdown',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new PointerEvent('pointerup',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new MouseEvent('mousedown',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new MouseEvent('mouseup',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{el.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{if(typeof el.click==='function')el.click();}catch(e){}}" +
            "function playEl(v){if(!v)return;if(!v.paused)return;try{v.muted=true;v.defaultMuted=true;v.setAttribute('muted','');v.autoplay=true;v.setAttribute('autoplay','');v.playsInline=true;v.setAttribute('playsinline','');v.setAttribute('webkit-playsinline','');}catch(e){}try{var p=v.play();if(p&&p['catch']){p['catch'](function(){try{v.muted=true;v.play();}catch(e2){}});}}catch(e){}}" +
            "function kick(root){if(!root)return;" +
            "var anyPlaying=false;" +
            "try{root.querySelectorAll('video').forEach(function(v){if(!v.paused)anyPlaying=true;else playEl(v);});}catch(e){}" +
            "try{if(typeof jwplayer!=='undefined'){try{var jws=jwplayer().getState();if(jws==='playing'||jws==='buffering')anyPlaying=true;else if(jws==='paused'||jws==='idle')jwplayer().play(true);}catch(e){}}}catch(e){}" +
            "try{root.querySelectorAll('media-player').forEach(function(mp){if(!mp.paused)anyPlaying=true;else{try{mp.muted=true;mp.autoplay=true;if(typeof mp.play==='function'){var p=mp.play();if(p&&p['catch'])p['catch'](function(){});}}catch(e){}}});}catch(e){}" +
            "if(anyPlaying)return;" +
            "try{if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()&&p.paused()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}});}}catch(e){}" +
            "try{root.querySelectorAll('iframe').forEach(function(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay')){ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');}});}catch(e){}" +
            "try{var btns=root.querySelectorAll('#player-button,#player-button-container,.player-button,[id*=\"player-button\"],.resume-dialog-accept,[class*=\"resume-dialog-accept\"],media-play-button,vds-play-button,.vds-play-button,.vjs-big-play-button,.dplayer-mobile-play,.dplayer-play-icon,button[data-plyr=\"play\"],.play-button,.play-btn,.btn-play,[class*=\"play-btn\"],[class*=\"play-button\"],.play,[data-action=\"play\"],button[title*=\"Play\" i],button[aria-label*=\"Play\" i],button[aria-label*=\"Reproducir\" i]');btns.forEach(function(b){if(b.offsetWidth>0||b.offsetHeight>0||b.offsetParent!==null||b.id==='player-button'||b.id==='player-button-container'||b.tagName==='MEDIA-PLAY-BUTTON'||b.tagName==='VDS-PLAY-BUTTON')triggerEl(b);});}catch(e){}" +
            "try{root.querySelectorAll('*').forEach(function(el){if(el.shadowRoot)kick(el.shadowRoot);});}catch(e){}" +
            "}" +
            "kick(document);" +
            "try{document.querySelectorAll('iframe').forEach(function(ifr){try{if(ifr.contentDocument)kick(ifr.contentDocument);}catch(e){}});}catch(e){}" +
            "}catch(e){}})();";

    public static final String SCRIPT_WEB_PLAYBACK_PROBE =
            "(function(){" +
            "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
            "var v=fV(document);" +
            "if(v){var playing=(!v.paused&&!v.ended&&!v.seeking);return 'video,'+(v.currentTime||0)+','+(v.readyState||0)+','+(playing?1:0)+','+(v.seeking?1:0);}" +
            "if(typeof jwplayer!=='undefined'){try{var jw=jwplayer(),s=jw.getState();if(s==='playing')return 'video,'+(typeof jw.getPosition==='function'?jw.getPosition():0)+',4,1';if(s==='buffering')return 'video,0,2,0';}catch(e){}}" +
            "var mp=document.querySelector('media-player');if(mp){var mpP=(!mp.paused&&!mp.seeking&&(mp.currentTime>0||mp.state==='playing'));return 'video,'+(mp.currentTime||0)+',4,'+(mpP?1:0)+','+(mp.seeking?1:0);}" +
            "var ifr=document.querySelector('iframe[src*=\"f75s\"],iframe[src*=\"filemoon\"],iframe[src*=\"n1mwq\"],iframe');if(ifr)return 'iframe,0,0,0';return 'none,0,0,0';})();";

    public static String buildPreloadServerSpecificJs(@Nullable String embedUrl) {
        if (embedUrl == null) return "";
        if (embedUrl.contains("filemoon") || embedUrl.contains("moonplayer")) {
            return "try{var style=document.createElement('style');style.textContent='body{background:black!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}.jw-controls,.jw-controlbar{opacity:0!important;}';document.head.appendChild(style);setTimeout(function(){document.querySelectorAll('video').forEach(v=>{v.style.width='100%';v.style.height='100%';})},1000);}catch(e){}";
        } else if (embedUrl.contains("streamwish") || embedUrl.contains("sfastwish")) {
            return "try{var style=document.createElement('style');style.textContent='#player,.player,.video-player{background:black!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}';document.head.appendChild(style);}catch(e){}";
        } else if (embedUrl.contains("voe") || embedUrl.contains("jamesbornmain")) {
            return "try{var style=document.createElement('style');style.textContent='video{width:100%!important;height:100%!important;object-fit:contain!important;}.spin,.spin *,.spin-hidden,[class*=\"spin\"],img.icon,#jw-loader,#jw-loader *,.guestMode,.guestMode *,.jw-display-icon-container,.jw-display-icon-container *,.jw-display-icon-display,.jw-icon-display,.jw-display,.jw-controls,.jw-controls *,.jw-controlbar,.jw-controlbar *,[class*=\"banner\"],[id*=\"banner\"],.voe-ad,.ad_container,.ad-container,[class*=\"ad-\"],[id*=\"ad-\"],[class*=\"-ad\"],[id*=\"-ad\"],iframe[src*=\"ad\"],iframe[src*=\"pop\"]{display:none!important;visibility:hidden!important;opacity:0!important;pointer-events:none!important;width:0!important;height:0!important;z-index:-9999!important;}';document.head.appendChild(style);document.querySelectorAll('video').forEach(v=>{v.style.width='100%';v.style.height='100%';});window.open=function(){return null;};}catch(e){}";
        } else if (embedUrl.contains("mp4upload")) {
            return "try{var ad=document.getElementById('overlayads');if(ad)ad.remove();var style=document.createElement('style');style.textContent='#overlayads{display:none!important;pointer-events:none!important;}video{width:100%!important;height:100%!important;object-fit:contain!important;}';document.head.appendChild(style);}catch(e){}";
        }
        return "";
    }

    public static final String SCRIPT_POPUP_BLOCK_BASIC =
            "window.confirm=function(){return true;};window.alert=function(){};window.prompt=function(){return '';};window.open=function(){return null;};";

    public static final String SCRIPT_RESIZE_CONTAIN_VIDEO =
            "try{document.querySelectorAll('video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');v.style.setProperty('transform','none','important');});document.querySelectorAll('.jw-video').forEach(v=>{v.style.setProperty('width','100%','important');v.style.setProperty('height','100%','important');v.style.setProperty('object-fit','contain','important');});}catch(e){}";

    public static final String SCRIPT_FORCE_AUDIO_UNMUTE =
            "(function(){try{" +
            "var unmuted=false;" +
            "function u(root){if(!root)return;" +
            "try{root.querySelectorAll('video,audio').forEach(function(v){try{v.muted=false;v.defaultMuted=false;v.removeAttribute('muted');v.volume=1.0;if(v.tagName==='AUDIO')v.style.display='none';unmuted=true;}catch(e){}});}catch(e){}" +
            "try{root.querySelectorAll('media-player').forEach(function(mp){try{mp.muted=false;unmuted=true;}catch(e){}});}catch(e){}" +
            "try{root.querySelectorAll('iframe').forEach(function(ifr){try{if(ifr.contentDocument)u(ifr.contentDocument);}catch(e){}});}catch(e){}" +
            "try{root.querySelectorAll('*').forEach(function(el){if(el.shadowRoot)u(el.shadowRoot);});}catch(e){}" +
            "}" +
            "u(document);" +
            "try{if(typeof jwplayer!=='undefined'){" +
            "try{jwplayer().setMute(false);jwplayer().setVolume(100);jwplayer().setControls(false);unmuted=true;}catch(e){}" +
            "try{if(jwplayer.getInstances){jwplayer.getInstances().forEach(function(p){try{p.setMute(false);p.setVolume(100);p.setControls(false);unmuted=true;}catch(e){}});}}catch(e){}" +
            "}}catch(e){}" +
            "try{if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()){p.muted(false);p.volume(1.0);unmuted=true;}}catch(e){}});}}catch(e){}" +
            "return unmuted?'1':'0';" +
            "}catch(e){return '0';}})();";

    public static final String SCRIPT_STOP_MEDIA_ELEMENTS =
            "(function(){try{document.querySelectorAll('video,audio').forEach(function(e){e.pause();e.currentTime=0;e.src='';e.load();});}catch(e){}})();";

    public static final String SCRIPT_WINDOW_CONFIRM_OVERRIDE =
            "try{window.confirm=function(){return true;};}catch(e){}";

    public static final String SCRIPT_FULLSCREEN_ENTER =
            "(function(){try{var st=document.getElementById('__app_fs_style');if(!st){st=document.createElement('style');st.id='__app_fs_style';document.head.appendChild(st);}st.textContent='html,body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}#root{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;z-index:2147483647!important;background:#000!important;}#content,.wrapper,.postbody,.megavid,.video-content,#embed_holder,.player-embed,#pembed{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;background:#000!important;z-index:2147483647!important;}#pembed iframe,#embed_holder iframe,iframe,video{width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;object-fit:contain!important;background:#000!important;}.th,#main-menu,#sidebar,#footer,.entry-content,.bixbox,.item.meta,.ts-breadcrumb,.naveps,.video-nav,.sosmed{display:none!important;}';}catch(e){}})();";

    public static final String SCRIPT_FULLSCREEN_EXIT =
            "(function(){try{var st=document.getElementById('__app_fs_style');if(st&&st.parentNode){st.parentNode.removeChild(st);}document.documentElement.style.removeProperty('overflow');document.body.style.removeProperty('overflow');}catch(e){}})();";

    public static final String SCRIPT_ALPHA_FULLSCREEN_FIX =
            "(function(){try{var css='html,body,#root,#content,#pembed,#embed_holder,.player-embed,.video-content,.wrapper{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}#pembed iframe,#embed_holder iframe,iframe,video{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;transform:none!important;object-fit:contain!important;background:#000!important;}';var st=document.getElementById('__alpha_fs_fix');if(!st){st=document.createElement('style');st.id='__alpha_fs_fix';document.head.appendChild(st);}st.textContent=css;var v=document.querySelector('video');if(v){try{v.style.setProperty('width','100vw','important');v.style.setProperty('height','100vh','important');v.style.setProperty('max-width','100vw','important');v.style.setProperty('max-height','100vh','important');}catch(e){}}var ifr=document.querySelector('#pembed iframe,#embed_holder iframe,iframe');if(ifr){try{ifr.style.setProperty('width','100vw','important');ifr.style.setProperty('height','100vh','important');ifr.style.setProperty('max-width','100vw','important');ifr.style.setProperty('max-height','100vh','important');}catch(e){}}}catch(e){}})();";

    public static final String SCRIPT_GET_VIDEO_PROGRESS_SNAPSHOT =
            "(function(){try{var v=document.querySelector('video');if(!v)return '0,0,0';var c=isFinite(v.currentTime)?Math.floor(v.currentTime*1000):0;var d=isFinite(v.duration)?Math.floor(v.duration*1000):0;var e=v.ended?1:0;return c+','+d+','+e;}catch(e){return '0,0,0';}})();";

    public static String buildResumeOnResumeScript(long tMs, double t, boolean resumeWebPlaying) {
        String action = resumeWebPlaying ? "v.play();" : "v.pause();";
        String fallbackAction = resumeWebPlaying ? "document.querySelectorAll('video').forEach(function(x){x.play();});" : "";
        return "(function(){try{" +
                "document.querySelectorAll('div').forEach(function(el){if(!el.querySelector('video')){var c=window.getComputedStyle(el);if((c.position==='fixed'||c.position==='absolute')&&(c.backgroundColor.includes('rgba(0,0,0,')||c.backgroundColor.includes('rgb(0,0,0)'))&&parseInt(c.zIndex)>100){el.remove();}}});" +
                "document.querySelectorAll('video').forEach(function(v){v.removeAttribute('controls');v.controls=false;});" +
                "var v=document.querySelector('video');if(v){if(" + tMs + ">0&&v.currentTime<0.1){v.currentTime=" + t + ";}" + action + "}else{" + fallbackAction + "}" +
                "}catch(e){}})();";
    }

    public static final String SCRIPT_WEB_END_DETECTOR =
            "(function(){" +
            "function fV(r){if(!r)return null;var v=r.querySelector('video');if(v)return v;var all=r.querySelectorAll('*');for(var i=0;i<all.length;i++){if(all[i].shadowRoot){v=fV(all[i].shadowRoot);if(v)return v;}}return null;}" +
            "var v=fV(document);" +
            "var cur=0,dur=0,paused=1,ended=false;" +
            "if(v){cur=v.currentTime||0;dur=(v.duration&&isFinite(v.duration))?v.duration:0;paused=v.paused?1:0;ended=v.ended||(dur>0&&dur-cur<=0);}" +
            "else if(typeof jwplayer!=='undefined'){try{var p=jwplayer();cur=p.getPosition?p.getPosition():0;dur=p.getDuration?p.getDuration():0;paused=(p.getState&&p.getState()==='playing')?0:1;ended=(p.getState&&p.getState()==='complete');}catch(e){}}" +
            "else{var mp=document.querySelector('media-player');if(mp){cur=mp.currentTime||0;dur=mp.duration||0;paused=mp.paused?1:0;ended=mp.ended||(dur>0&&dur-cur<=0);}}" +
            "if(!v&&cur===0&&dur===0){var tries=window.__webviewVideoTries||0;window.__webviewVideoTries=tries+1;if(tries>10)return 'none,0,0,1';return 'retry,0,0,1';}" +
            "window.__webviewVideoTries=0;" +
            "if(!dur||isNaN(dur))return 'playing,0,0,1';" +
            "var r=dur-cur;" +
            "var state=ended||r<=0?'ended':(paused===1?'paused':((dur>0&&cur/dur>=" + PlaybackConstants.WATCHED_TRIGGER_PERCENTAGE + ")?'near':'playing'));" +
            "return state+','+cur+','+dur+','+paused;})();";
}

