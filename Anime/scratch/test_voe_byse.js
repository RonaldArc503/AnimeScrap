let ensureWebPlaybackStarts = "(function(){var v=document.querySelector('video');if(!v){var ifr=document.querySelector('iframe[src*=\"f75s\"],iframe[src*=\"filemoon\"],iframe[src*=\"jw\"],iframe[src*=\"n1mwq\"],iframe');if(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay'))ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');return 'iframe-ready';}return 'no-video';}if(v.error)return 'error';try{v.autoplay=true;v.playsInline=true;v.setAttribute('playsinline','');if(v.paused){v.muted=true;v.defaultMuted=true;v.setAttribute('muted','');if(typeof videojs!=='undefined'){try{var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()&&p.paused()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}});}catch(e){}}var p=v.play();if(p&&p['catch']){p['catch'](function(){});}}}catch(e){}if(v.readyState>=2){return (v.paused?'ready-paused':'playing');}if(v.currentSrc||v.src){return 'loading';}return 'no-src';})();";

let forceWebAutoplayLoop = "(function(){try{" +
    "try{var ad=document.getElementById('overlayads');if(ad)ad.remove();}catch(e){}" +
    "function triggerEl(el){if(!el)return;try{el.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));}catch(e){}try{if(typeof el.click==='function')el.click();}catch(e){}}" +
    "function playEl(v){if(!v)return;if(!v.paused&&v.currentTime>0)return;try{v.muted=true;v.defaultMuted=true;v.setAttribute('muted','');v.autoplay=true;v.setAttribute('autoplay','');v.playsInline=true;v.setAttribute('playsinline','');v.setAttribute('webkit-playsinline','');}catch(e){}try{var p=v.play();if(p&&p['catch']){p['catch'](function(){try{v.muted=true;v.play();}catch(e2){}});}}catch(e){}}" +
    "function kick(root){if(!root)return;" +
    "var anyPlaying=false;" +
    "try{root.querySelectorAll('video').forEach(function(v){if(!v.paused&&v.currentTime>0)anyPlaying=true;else playEl(v);});}catch(e){}" +
    "if(anyPlaying)return;" +
    "try{if(typeof videojs!=='undefined'){var vjs=videojs.getAllPlayers?videojs.getAllPlayers():(videojs.players?Object.values(videojs.players):[]);vjs.forEach(function(p){try{if(p&&!p.isDisposed()&&p.paused()){p.muted(true);p.volume(0);var pr=p.play();if(pr&&pr['catch'])pr['catch'](function(){});}}catch(e){}});}}catch(e){}" +
    "try{root.querySelectorAll('media-player').forEach(function(mp){try{if(mp.paused){mp.muted=true;mp.autoplay=true;if(typeof mp.play==='function'){var p=mp.play();if(p&&p['catch'])p['catch'](function(){});}}}catch(e){}});}catch(e){}" +
    "try{root.querySelectorAll('iframe').forEach(function(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay')){ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');}});}catch(e){}" +
    "try{var btns=root.querySelectorAll('media-play-button,vds-play-button,.vds-play-button,.vjs-big-play-button,.jw-display-icon-container,.dplayer-mobile-play,.dplayer-play-icon,button[data-plyr=\"play\"],.play-btn,.play-button');btns.forEach(function(b){if(b.offsetWidth>0||b.offsetHeight>0||b.offsetParent!==null)triggerEl(b);});}catch(e){}" +
    "try{root.querySelectorAll('*').forEach(function(el){if(el.shadowRoot)kick(el.shadowRoot);});}catch(e){}" +
    "}" +
    "kick(document);" +
    "try{document.querySelectorAll('iframe').forEach(function(ifr){try{if(ifr.contentDocument)kick(ifr.contentDocument);}catch(e){}});}catch(e){}" +
    "}catch(e){}})();";

let injectByseEmbedMode = "(function(){try{" +
    "var p=(location&&location.pathname)?location.pathname:'';if(p.indexOf('/e/')!==0){return;}" +
    "if(document.documentElement&&!document.documentElement.classList.contains('video-embed-mode')){document.documentElement.classList.add('video-embed-mode');}" +
    "if(document.body&&!document.body.classList.contains('video-embed-mode')){document.body.classList.add('video-embed-mode');}" +
    "var st=document.getElementById('__byse_embed_fix');if(!st){st=document.createElement('style');st.id='__byse_embed_fix';document.head.appendChild(st);}" +
    "st.textContent='html,body,#root{margin:0!important;padding:0!important;width:100%!important;height:100%!important;overflow:hidden!important;background:#000!important;}iframe{width:100%!important;height:100%!important;border:none!important;}';" +
    "function fixIframes(){document.querySelectorAll('iframe').forEach(function(ifr){var a=ifr.getAttribute('allow')||'';if(!a.includes('autoplay')){ifr.setAttribute('allow',(a?a+'; ':'')+'autoplay *; fullscreen *');}});}fixIframes();" +
    "if(!window.__byseObs){window.__byseObs=new MutationObserver(fixIframes);window.__byseObs.observe(document.documentElement,{childList:true,subtree:true});}" +
    "}catch(e){}})();";

[
    ["ensureWebPlaybackStarts", ensureWebPlaybackStarts],
    ["forceWebAutoplayLoop", forceWebAutoplayLoop],
    ["injectByseEmbedMode", injectByseEmbedMode]
].forEach(([n, s]) => {
    try {
        new Function(s);
        console.log(n, "is valid!");
    } catch(e) {
        console.error(n, "ERROR:", e.message);
    }
});
