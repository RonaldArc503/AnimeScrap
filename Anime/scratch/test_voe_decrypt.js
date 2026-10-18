const fs = require('fs');

const html = fs.readFileSync('scratch/james.html', 'utf8');
const match = html.match(/<script type="application\/json">(\[.*?\])<\/script>/s);
if (!match) {
    console.error('No JSON match!');
    process.exit(1);
}

const payloadArray = JSON.parse(match[1]);
const ciphertext = payloadArray[0];

function rot13(str) {
    let out = '';
    for (let i = 0; i < str.length; i++) {
        let c = str.charCodeAt(i);
        if (c >= 65 && c <= 90) c = (c - 65 + 13) % 26 + 65;
        else if (c >= 97 && c <= 122) c = (c - 97 + 13) % 26 + 97;
        out += String.fromCharCode(c);
    }
    return out;
}

function replaceDelims(str) {
    const delims = ['@$', '^^', '~@', '%?', '*~', '!!', '#&'];
    for (const d of delims) {
        str = str.replaceAll(d, '_');
    }
    return str;
}

function decrypt(ct) {
    const s1 = rot13(ct);
    const s2 = replaceDelims(s1);
    const s3 = s2.split('_').join('');
    const s4 = Buffer.from(s3, 'base64').toString('binary');
    const s5 = [];
    for (let i = 0; i < s4.length; i++) {
        s5.push(String.fromCharCode(s4.charCodeAt(i) - 3));
    }
    const s6 = s5.join('').split('').reverse().join('');
    const s7 = Buffer.from(s6, 'base64').toString('utf8');
    return JSON.parse(s7);
}

const result = decrypt(ciphertext);
console.log('Decrypted result:');
console.log(JSON.stringify(result, null, 2));
