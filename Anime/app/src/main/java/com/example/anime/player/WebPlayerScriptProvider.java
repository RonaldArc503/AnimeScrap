package com.example.anime.player;

import android.util.Log;
import android.webkit.WebView;

import androidx.annotation.Nullable;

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
}
