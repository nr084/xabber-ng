// Usage: node scripts/build-stickers.cjs [catalog-output.html]
const fs = require('node:fs');
const path = require('node:path');
const packs = [
 ['Коты','Cats','#eda95d','#fae0aa','cat'], ['Собаки','Dogs','#bf8061','#ffe0b9','dog'],
 ['Космос','Space','#979ef0','#e4e6ff','space'], ['Лисы','Foxes','#ef8053','#ffe8cb','fox'],
 ['Лягушки','Frogs','#79bf84','#dbf3ab','frog'], ['Роботы','Robots','#78bdcd','#c9f8f6','robot'],
 ['Зайцы','Rabbits','#c392cc','#f9d5ea','rabbit'], ['Привидения','Ghosts','#9cb0e7','#f2f0ff','ghost'],
 ['Медведи','Bears','#a77a64','#efc5a5','bear'], ['Динозавры','Dinosaurs','#51a995','#c6edb0','dino']
];
const poses = [
 ['Привет','Hello'],['Ура','Hooray'],['Любовь','Love'],['Смеюсь','Laughing'],
 ['Задумался','Thinking'],['Удивление','Surprised'],['Спокойной ночи','Good night'],['Спасибо','Thank you'],
 ['Всё отлично','All good'],['Грущу','Sad'],['Злюсь','Angry'],['Жду','Waiting'],
 ['Праздник','Party'],['Обнимашки','Hugs'],['Победа','Victory'],['Перерыв','Taking a break'],
 ['Договорились','Agreed'],['Прости','Sorry'],['Уже в пути','On my way'],['До встречи','See you']
];
const ink='#534653', white='#fff9ed', pink='#e889a2', gold='#f5c46e', blue='#83bfd7';
const heart='M0 17 C-41 -8 -20 -32 0 -15 C20 -32 41 -8 0 17Z';
const star='M0 -23 L7 -8 L23 -6 L11 5 L14 22 L0 14 L-14 22 L-11 5 L-23 -6 L-7 -8Z';
function art([,,color,light,kind], pose) {
  const layers=[];
 const d=(path,fill,stroke=ink,w=3.5)=>layers.push([path,fill,stroke,w]);
 const highlights = {cat:'#ffcc8f', dog:'#efb88e', space:'#c4b8ff', fox:'#ffac88', frog:'#b7db9e',
   robot:'#a5e0e1', rabbit:'#ebbde7', ghost:'#fdfaff', bear:'#dcaa8e', dino:'#9ed8b2'};
 function shade(path, fill) { d(path,fill,'none',0); }
 const e=(x,y,a,b,f,s=ink,w=5)=>d(`M${x-a} ${y} a${a} ${b} 0 1 0 ${2*a} 0 a${a} ${b} 0 1 0 -${2*a} 0Z`,f,s,w);
 const line=(p,c=ink,w=5)=>d(p,'none',c,w);
 const symbol=(path,x,y,scale,f)=>d(path.replace(/([+-]?\d+) ([+-]?\d+)/g,(_,a,b)=>`${x+Number(a)*scale} ${y+Number(b)*scale}`),f,ink,3);
 const raised=[0,1,7,8,13,14,16,19].includes(pose);
 const head = 'M55 139 C51 101 77 69 126 67 C174 65 204 91 205 135 C205 177 175 191 130 191 C81 191 54 177 55 139Z';

 if(kind==='cat'||kind==='fox') {
   d('M59 120 Q47 58 57 43 Q96 48 109 88 M150 86 Q179 47 197 45 Q209 80 197 121',color);
   d('M66 89 L64 56 Q83 63 94 87 M166 87 Q177 66 192 57 L191 93',pink,'none');
 }
 if(kind==='rabbit') {
   e(91,72,17,45,color);e(159,66,17,50,color);
   e(91,66,7,30,pink,'none');e(159,62,7,33,pink,'none');
 }
 if(kind==='bear'){e(71,97,26,26,color);e(183,95,25,25,color);e(70,94,12,12,light,'none');e(184,94,12,12,light,'none');}
 if(kind==='robot'){
   line('M124 78 L126 46');e(126,42,10,10,gold);
   d('M53 109 Q42 109 42 122 L42 150 Q42 162 56 162 L62 162 M204 109 Q217 105 217 124 L217 148 Q217 161 201 163',gold);
 }
 if(kind==='frog'){e(82,104,30,29,color); e(172,101,31,31,color);}
 if(kind==='dino'){
   d('M113 83 Q116 42 137 48 L147 73 Q166 48 177 58 L181 87 Q200 72 211 85 L207 123Z',gold);
   d('M177 199 Q221 184 231 156 Q241 204 189 220Z',color);
 }
 if(kind==='space') {line('M90 95 L75 62 M167 92 L185 59');e(73,57,9,9,gold);e(188,53,9,9,pink);}
 if(kind==='ghost') {
   d('M55 146 Q47 144 47 156 Q48 174 68 180 L64 212 Q67 229 84 216 Q100 196 111 215 Q122 232 138 218 Q152 199 167 217 Q182 228 195 210 L199 177 Q220 171 216 152 Q211 143 199 150 C208 92 174 67 128 67 C84 67 48 101 55 146Z',light);
 } else {
   d('M81 177 Q75 190 77 211 Q83 228 129 226 Q175 230 184 211 Q185 190 175 178Z',color);
   e(129,207,33,16,light,'none');
   if (kind==='robot') d('M77 78 L180 78 Q202 78 202 103 L202 163 Q202 188 178 188 L77 188 Q54 188 54 164 L54 102 Q54 78 77 78Z',color);
   else d(kind==='frog'?'M53 133 Q60 103 85 105 Q104 101 128 111 Q147 103 173 101 Q203 106 207 137 Q217 183 131 191 Q49 190 53 133Z':head,color);
 }
 if(kind!=='robot' && kind!=='ghost' && kind!=='space'){
   shade('M62 134 Q61 108 79 92 Q99 76 129 77 Q155 76 181 92 Q148 83 126 86 Q77 89 62 134Z',highlights[kind]);
   shade('M65 157 Q89 179 128 179 Q179 179 197 148 Q194 177 169 184 Q135 196 98 184 Q73 177 65 157Z',highlights[kind]);
   e(82,138,4,3,white,'none');e(175,137,4,3,white,'none');
 }
 if(kind==='dog'){
   d('M67 87 Q40 85 36 133 Q37 160 60 162 Q75 153 72 105Z','#925b70');
   d('M188 87 Q216 84 222 131 Q221 158 199 162 Q185 157 185 106Z','#925b70');
   e(98,131,19,23,light,'none');
 }
 if(kind==='fox')d('M59 133 Q85 128 126 160 Q161 128 202 132 Q195 180 130 184 Q71 180 59 133Z',light,'none');
 if(kind==='bear'||kind==='dog')e(128,152,34,25,light,'none');
 if(kind==='robot')d('M80 109 H177 Q186 109 186 119 V153 Q186 164 176 164 H81 Q71 164 71 153 V119 Q71 109 80 109Z','#334261','none');
 if(kind==='space')d('M67 125 Q82 90 128 91 Q177 91 194 125 Q188 166 130 169 Q75 168 67 125Z','#434673','none');
 const face = kind==='space'||kind==='robot' ? white : ink;
 const teeth = kind==='dino' || kind==='cat';
 e(80,146,11,5,pink,'none');e(176,146,11,5,pink,'none');
 if ([1,3,7,13,14].includes(pose)) line('M90 129 Q100 115 110 129 M147 129 Q157 115 167 129',face);
 else if(pose===6)line('M89 128 Q100 137 111 128 M147 128 Q158 137 168 128',face);
 else if (pose===4||pose===8) {line('M90 127 Q100 117 110 127',face);e(157,129,5,8,face,'none');}
 else if(pose===10) {line('M89 117 L109 125 M148 125 L168 117',face);e(100,134,5,7,face,'none');e(157,134,5,7,face,'none');}
 else {e(100,129,7,pose===5?13:9,face,'none');e(157,129,7,pose===5?13:9,face,'none');}
 if([1,3,12,14].includes(pose)) {
    d('M110 150 Q129 157 149 149 Q146 177 129 176 Q113 175 110 150Z',face,'none');
    e(130,168,10,5,pink,'none');
    if(teeth)d('M116 154 L123 160 L125 155Z',white,'none');
 } else if(pose===5) e(129,156,9,11,face,'none');
 else if(pose===9||pose===10||pose===17)line('M116 163 Q129 150 142 163',face);
 else if(pose===4||pose===6||pose===11)line('M122 156 L136 157',face);
 else line('M115 153 Q128 166 142 153',face);
 if(kind==='cat'){line('M56 146 L80 150 M55 155 L78 157 M177 149 L199 144 M179 157 L201 154',ink,2.5);}
 if(raised){e(pose===0?192:69,pose===13?181:160,14,22,light);e(pose===0?79:189,pose===13?181:pose===1?150:185,14,19,color);}
 switch(pose){
 case 0: line('M210 130 Q224 119 222 105 M219 141 Q236 128 235 116',ink,3);break;
 case 1: symbol(star,35,80,.62,gold);symbol(star,221,61,.64,pink);break;
 case 2: symbol(heart,128,203,1.42,pink);symbol(heart,210,69,.65,pink);break;
 case 3: d('M86 134 Q66 139 71 153 Q82 162 86 134 M170 135 Q189 138 187 150 Q177 161 170 135',blue,'none');break;
 case 4: e(157,179,15,12,light);e(208,95,6,6,gold);e(225,79,9,9,gold);break;
 case 5: line('M220 67 L218 94',ink,7);e(217,107,4,4,ink,'none');break;
 case 6: d('M200 45 Q178 65 208 82 Q177 90 174 63 Q173 49 200 45Z',gold);symbol(star,228,48,.38,gold);break;
 case 7: line('M128 219 L143 176',ink,4);e(147,171,13,12,pink);e(128,210,12,10,light);break;
 case 8: d('M188 205 L187 181 Q192 176 198 180 L200 168 Q202 158 210 163 L212 180 Q233 178 231 190 L227 205Z',gold);break;
 case 9: d('M105 137 Q89 158 98 165 Q113 168 105 137Z',blue);break;
 case 10: line('M201 52 L207 62 L217 55 M216 76 L207 69 L200 79','#d95871',4);break;
 case 11: e(129,207,23,16,'#f8ead2');line('M129 198 L129 208 L138 211',ink,3);break;
 case 12: d('M98 74 L132 27 L162 73Z',pink);e(132,27,8,8,gold);symbol(star,222,102,.46,gold);break;
 case 13: symbol(heart,133,203,1.23,pink);e(100,193,12,13,light);e(166,193,12,13,light);break;
 case 14: d('M111 194 H147 L143 207 Q138 214 132 215 V222 H140 V228 H119 V222 H126 V215 Q112 211 111 194Z',gold);symbol(star,217,72,.52,gold);break;
 case 16: d('M103 195 Q104 183 117 181 H145 Q155 181 156 194 V208 Q155 220 144 220 H114 Q102 220 102 207Z','#b7dca6');line('M115 200 l9 8 l17 -16','#47765c',5);break;
 case 17: d('M106 204 Q113 178 122 184 L129 196 L138 184 Q149 183 153 204 Q145 217 128 216 Q115 215 106 204Z',light);e(95,150,6,3,pink,'none');e(163,150,6,3,pink,'none');break;
 case 18: d('M159 205 Q162 183 181 183 H198 Q217 183 217 202 V215 H157Z',gold);line('M174 184 V177 Q174 171 182 171 H196 Q203 171 203 179 V184');e(172,216,5,5,ink,'none');e(204,216,5,5,ink,'none');line('M219 201 h18 M223 191 h12','#ba7c83',3);break;
 case 19: line('M209 120 Q223 110 223 97 M221 135 Q236 119 237 109','#ba7c83',3);symbol(heart,44,74,.47,pink);e(187,157,15,24,light);break;
 case 15: d('M104 187 H147 V208 Q145 221 127 221 Q108 221 104 207Z',white);line('M147 190 Q170 186 167 198 Q163 205 147 205 M119 183 Q114 175 123 171 M135 183 Q130 174 138 169',ink,4);break;
 }
 const lean=[-9,-10,5,10,-8,-3,13,-8,7,-11,5,3,-7,0,-9,4,8,-11,-13,10][pose];
 const scale=[1.04,1.02,1.04,1.05,1.06,1.02,1.01,1.04,1.03,1.09,1.06,1.04,1,1.06,1.03,1.05,1.04,1.07,1.0,1.01][pose];
 const shift=[3,-5,2,-3,0,-4,4,2,0,2,2,0,-2,2,-3,1,0,4,0,1][pose];
 const outline=layers.filter(([,fill,stroke])=>fill!=='none' && stroke===ink)
   .map(([path])=>[path,'none','#fff6ed',10]);
 return [...outline,...layers].map(layer=>[...layer,lean,scale,shift]);
}
const categories = [
 ['Приветствия','Greetings',0,19], ['Реакции','Reactions',5,4], ['Тепло','Affection',2,13],
 ['Юмор','Humor',3,10], ['Спасибо','Thanks',7,17], ['Поддержка','Support',9,8],
 ['Договорились','Agreed',16,11], ['Праздник','Celebrations',12,14],
 ['В пути','On the go',18,1], ['Уют','Cozy',6,15]
];
const output = categories.map(([ru,en,...actions])=>({ru,en,stickers:actions.flatMap(action=>
 packs.map(pack=>({id:pack[4]+'-'+action,ru:poses[action][0]+' · '+pack[0],en:poses[action][1]+' · '+pack[1],layers:art(pack,action)})))}));
const out=path.resolve(__dirname, '../xabber/src/main/assets');
fs.mkdirSync(out,{recursive:true});
fs.writeFileSync(out+'/illustrated-stickers.json',JSON.stringify(output));
const svg=layers=>'<svg viewBox="0 0 256 256" aria-hidden="true">'+layers.map(([p,f,s,w,lean,scale,shift])=>`<path transform="translate(128 ${128+shift}) rotate(${lean}) scale(${scale}) translate(-128 -128)" d="${p}" fill="${f}" stroke="${s}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"/>`).join('')+'</svg>';
const style=':root{color-scheme:light dark}body{font:16px system-ui;margin:0 auto;max-width:1180px;padding:32px}h1{font-size:clamp(28px,6vw,48px);margin:0}nav{display:flex;flex-wrap:wrap;gap:8px;margin:20px 0}a{color:inherit}nav a{padding:7px 12px;border:1px solid #8794ab;border-radius:20px;text-decoration:none}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(110px,1fr));gap:10px}figure{margin:0;text-align:center;padding:4px 4px 10px;background:#a5b4ce1a;border-radius:22px}svg{width:100%;max-width:112px;display:block;margin:auto}figcaption{font-size:13px}section{margin-bottom:28px}';
const html='<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Стикеры Xabber NG</title><style>'+style+'</style><h1>Стикеры Xabber NG</h1><p>200 рисунков · 10 поводов</p><nav>'+output.map((p,i)=>`<a href="#pack-${i}">${p.ru}</a>`).join('')+'</nav>'+output.map((p,i)=>`<section id="pack-${i}"><h2>${p.ru}</h2><div class="grid">`+p.stickers.map(s=>`<figure>${svg(s.layers)}<figcaption>${s.ru}</figcaption></figure>`).join('')+'</div></section>').join('');
if (process.argv[2]) fs.writeFileSync(path.resolve(process.argv[2]),html);
console.log(output.length+' packs with '+output.reduce((n,p)=>n+p.stickers.length,0)+' illustrations');
