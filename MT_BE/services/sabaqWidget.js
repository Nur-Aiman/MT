const crypto = require('node:crypto')

// Keep the same Uthmani page division as SabaqModal.jsx.
const countArabicLetters = (input) => {
  if (!input) return 0;
  // strip diacritics
  let s = input.replace(/[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED]/g, '');
  // strip tatweel
  s = s.replace(/\u0640/g, '');
  // keep Arabic letters only
  s = s.replace(/[^ء-ي؀-ۿ]/g, '');
  return s.length;
};

const divideIntoFiveSections = (ayahs) => {
  const N = ayahs?.length || 0;
  if (N === 0) return [];

  const totalLetters = ayahs.reduce((s, a) => s + a.letters, 0);

  const sections = [];
  let start = 0;            // start index of current section
  let usedLetters = 0;      // letters already assigned to previous sections

  // Decide the first 4 cut points; the 5th section is the remainder
  for (let s = 1; s <= 4 && start < N; s++) {
    let remainingAyahs = N - start;
    let remainingSections = 5 - s; // how many sections will remain AFTER we cut
    if (remainingAyahs <= remainingSections) break; // must leave 1 ayah for each remaining section

    // Dynamic target based on remaining letters and remaining sections (including this one)
    const lettersLeft = totalLetters - usedLetters;
    const target = lettersLeft / (remainingSections + 1);

    let end = start;
    let sum = ayahs[end].letters;

    // extend until we hit target, but ensure we leave at least 1 ayah per remaining section
    while (
      end + 1 < N &&
      sum < target &&
      (N - (end + 1)) > remainingSections // keep at least 1 ayah for each remaining section
    ) {
      end++;
      sum += ayahs[end].letters;
    }

    sections.push({ ayahs: ayahs.slice(start, end + 1), letters: sum });
    usedLetters += sum;
    start = end + 1;
  }

  // Remainder becomes the last section (if any)
  if (start < N) {
    const tail = ayahs.slice(start);
    sections.push({
      ayahs: tail,
      letters: tail.reduce((s, a) => s + a.letters, 0),
    });
  }

  // Cap to at most 5 sections
  return sections.slice(0, 5);
};


const digest = value => crypto.createHash('sha256').update(value).digest()
function selectAyahs(row, rawAyahs) {
  const chapter = Math.floor(Number(row.chapter_number))
  if (!Number.isInteger(chapter) || chapter < 1 || chapter > 114) throw new Error('Invalid chapter')
  const page = Number(row.page)
  if (!Number.isInteger(page) || page < 1 || page > 604) throw new Error('Invalid page')
  if (!Array.isArray(rawAyahs) || !rawAyahs.length) throw new Error('Missing page')
  const ayahs = rawAyahs.map(a => {
    if (!Number.isInteger(a.surah?.number) || !Number.isInteger(a.numberInSurah) || typeof a.text !== 'string' || !a.text.trim()) throw new Error('Invalid Quran response')
    return { surah: a.surah.number, verse: a.numberInSurah, text: a.text, letters: countArabicLetters(a.text), name: a.surah.englishName }
  })
  const sections = divideIntoFiveSections(ayahs)
  let selected = String(row.section || '').split(',').map(s => Number(s.trim())).filter(Boolean).sort((a,b) => a-b)
  if (!selected.length) selected = [1]
  selected = selected.filter(n => Number.isInteger(n) && n >= 1 && n <= sections.length)
  if (selected.length > 1 && selected[selected.length-1] - selected[0] + 1 !== selected.length) {
    const min = selected[0], max = selected[selected.length-1]
    selected = Array.from({ length: max-min+1 }, (_,i)=>min+i)
  }
  const chapterAyahs = ayahs.filter(a=>a.surah===chapter)
  let chosen = selected.flatMap(n => sections[n-1].ayahs).filter(a=>a.surah===chapter)
  if (!chosen.length) chosen = chapterAyahs
  if (!chosen.length) throw new Error('Chapter not on saved page')
  const begin = chosen[0].verse, end = chosen[chosen.length-1].verse
  // Frontend displays the complete range, even if selected section indices repeat.
  const verses = chapterAyahs.filter(a=>a.verse>=begin && a.verse<=end)
  return { chapterNumber: chapter, chapterName: verses[0].name || row.chapter_name || '', page, beginning: begin, ending: end, ayahs: verses.map(a=>({number:a.verse,text:a.text})) }
}

function createSabaqWidgetHandler({pool, axios, env=process.env}) {
  return async (req,res) => {
    res.set('Cache-Control','no-store')
    const expected = env.SABAQ_WIDGET_TOKEN || ''
    const userId = Number(env.SABAQ_WIDGET_USER_ID)
    if (!/^[a-f0-9]{64}$/i.test(expected) || !Number.isSafeInteger(userId) || userId <= 0) return res.status(503).json({error:'Widget unavailable'})
    const supplied = /^Bearer ([a-f0-9]{64})$/i.exec(req.headers.authorization || '')?.[1]
    if (!supplied || !crypto.timingSafeEqual(digest(supplied), digest(expected))) return res.status(401).json({error:'Unauthorized'})
    try {
      const { rows } = await pool.query('SELECT chapter_number, chapter_name, page, section FROM sabaq_tracker WHERE user_id = $1 ORDER BY id DESC LIMIT 1',[userId])
      if (!rows.length) return res.status(200).json({sabaq:null})
      const page = Number(rows[0].page)
      if (!Number.isInteger(page) || page < 1 || page > 604) return res.status(422).json({error:'Saved Sabaq is invalid'})
      const { data } = await axios.get('https://api.alquran.cloud/v1/page/'+page+'/quran-uthmani',{timeout:10000,maxRedirects:0})
      return res.json({sabaq:selectAyahs(rows[0],data?.data?.ayahs)})
    } catch {
      return res.status(502).json({error:'Unable to load Sabaq'})
    }
  }
}
module.exports = { createSabaqWidgetHandler, selectAyahs }
