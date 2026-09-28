const fs = require('fs');

const loader = fs.readFileSync('scratch/voe_loader.js', 'utf8');

const targetIdx = loader.indexOf('function _0x469900');
console.log(loader.substring(targetIdx - 2000, targetIdx + 500));
