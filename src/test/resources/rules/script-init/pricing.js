// Common functions of the pricing rules
const VAT = 0.2;

function round2(v)  { return Math.round(v * 100) / 100; }
function withVat(v) { return round2(v * (1 + VAT)); }
