const https = require('https');

https.get('https://byselapuix.com/assets/index-DocunfmE.js', { headers: { 'Referer': 'https://animeav1.com/' } }, res => {
    let d = '';
    res.on('data', c => d += c);
    res.on('end', () => {
        const m = d.match(/https?:\/\/[^"'`\s]+\.org[^"'`\s]*/g);
        console.log("Found URLs:", m);
        const ifr = d.match(/<iframe[^>]*>/g);
        console.log("Found iframe tags in JS:", ifr);
        // Find iframe creation
        let idx = d.indexOf('createElement("iframe")');
        if (idx !== -1) {
            console.log("createElement iframe context:", d.substring(idx - 100, idx + 300));
        }
    });
});
