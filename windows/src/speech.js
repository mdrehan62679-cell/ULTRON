// Same voice rules as the phone app: Hinglish words are spoken as Hindi, in short pieces.
const PAIRS = `aap:आप aapka:आपका aapki:आपकी aapke:आपके aapko:आपको main:मैं mein:में mera:मेरा meri:मेरी mere:मेरे mujhe:मुझे
hum:हम hamara:हमारा tum:तुम tumhara:तुम्हारा hai:है hain:हैं hoon:हूँ hun:हूँ ho:हो tha:था thi:थी the:थे
hoga:होगा hogi:होगी honge:होंगे hua:हुआ hui:हुई hue:हुए raha:रहा rahi:रही rahe:रहे gaya:गया gayi:गई gaye:गए
kar:कर karo:करो karna:करना karne:करने karta:करता karti:करती karte:करते karun:करूँ karoon:करूँ karu:करूँ
karunga:करूँगा kiya:किया kijiye:कीजिए kariye:करिए karein:करें karen:करें diya:दिया diye:दिए dijiye:दीजिए
do:दो de:दे lo:लो le:ले liya:लिया lijiye:लीजिए lijie:लीजिए laga:लगा lagao:लगाओ lag:लग
kya:क्या kyun:क्यों kyon:क्यों kaise:कैसे kaisa:कैसा kahan:कहाँ kab:कब kaun:कौन kitna:कितना kitne:कितने kitni:कितनी
nahi:नहीं nahin:नहीं haan:हाँ han:हाँ ji:जी bhi:भी hi:ही to:तो toh:तो aur:और ya:या lekin:लेकिन magar:मगर
agar:अगर phir:फिर fir:फिर ab:अब abhi:अभी aaj:आज kal:कल yeh:यह ye:ये woh:वह wo:वो is:इस us:उस iska:इसका uska:उसका
ka:का ki:की ke:के ko:को se:से par:पर pe:पे tak:तक liye:लिए saath:साथ baad:बाद pehle:पहले
bataiye:बताइए batao:बताओ bata:बता bataun:बताऊँ sakta:सकता sakti:सकती sakte:सकते chahiye:चाहिए chahte:चाहते
chahta:चाहता kuch:कुछ sab:सब bahut:बहुत thoda:थोड़ा accha:अच्छा acha:अच्छा theek:ठीक thik:ठीक sahi:सही
chalu:चालू band:बंद khol:खोल khul:खुल kholo:खोलो chalao:चलाओ chal:चल bhej:भेज bhejo:भेजो bheja:भेजा
suno:सुनो suna:सुना boliye:बोलिए bolo:बोलो dekh:देख dekho:देखो dekhta:देखता ruko:रुको rukiye:रुकिए
shukriya:शुक्रिया dhanyavaad:धन्यवाद maaf:माफ़ kaam:काम waqt:वक़्त samay:समय din:दिन raat:रात subah:सुबह
shaam:शाम ghar:घर paani:पानी khana:खाना naam:नाम baat:बात mausam:मौसम taiyar:तैयार madad:मदद
ek:एक teen:तीन chaar:चार paanch:पाँच koi:कोई wala:वाला wali:वाली wale:वाले apna:अपना apni:अपनी apne:अपने
assalamualaikum:अस्सलामुअलैकुम walaikum:वालेकुम salaam:सलाम boss:बॉस ultron:अल्ट्रॉन mil:मिल mila:मिला
milega:मिलेगा khatam:ख़त्म shuru:शुरू aaya:आया aayi:आई aa:आ ja:जा jao:जाओ jaiye:जाइए rakh:रख rakha:रखा`;

const WORDS = new Map(PAIRS.split(/\s+/).map(p => p.split(':')));
const AMBIGUOUS = new Set('main the to do is us par me de le lo ab hi ho se ya din band pe teen han'.split(' '));

function isHinglish(text) {
  const found = (text.match(/[A-Za-z]+/g) || []).map(w => w.toLowerCase());
  return found.filter(w => WORDS.has(w) && !AMBIGUOUS.has(w)).length >= 2 ||
    found.some(w => w === 'assalamualaikum' || w === 'boliye' || w === 'bataiye');
}

function prepare(text) {
  if (!/[\u0900-\u097F]/.test(text) && !isHinglish(text)) return { text, lang: 'en' };
  return { text: text.replace(/[A-Za-z]+/g, w => WORDS.get(w.toLowerCase()) || w), lang: 'hi' };
}

function chunks(text, max = 180) {
  const out = [];
  const plain = text.replace(/[*_`#]+/g, '').replace(/https?:\/\/\S+/g, 'link');
  for (const sentence of plain.split(/(?<=[.!?।])\s+|\n+/).map(s => s.trim()).filter(Boolean)) {
    let rest = sentence;
    while (rest.length > max) {
      let cut = Math.max(...[',', ';', ':'].map(c => rest.lastIndexOf(c, max)));
      if (cut < max / 3) cut = rest.lastIndexOf(' ', max);
      if (cut <= 0) cut = max - 1;
      out.push(rest.slice(0, cut + 1).trim());
      rest = rest.slice(cut + 1).trim();
    }
    if (rest) out.push(rest);
  }
  return out;
}

module.exports = { prepare, chunks, isHinglish };
