// Servidor Xtream Codes FALSO, só para desenvolvimento: transforma a lista legal de teste
// (lista-teste-completa.m3u: canais abertos + filmes em domínio público/CC do archive.org)
// numa API player_api.php, para testar o modo Xtream do app sem depender de provedor.
//
//   node scripts/xtream-teste.mjs "..\2 - Files\lista-teste-completa.m3u" 8767
//   No emulador: servidor http://10.0.2.2:8767  usuário teste  senha teste
//
// Os streams respondem com 302 para o endereço original da lista. Imita a bagunça dos
// painéis reais (números como string, backdrop_path em lista) para exercitar o parse tolerante.
import http from 'node:http';
import fs from 'node:fs';

const listPath = process.argv[2] ?? '../2 - Files/lista-teste-completa.m3u';
const port = Number(process.argv[3] ?? 8767);
const USER = 'teste', PASS = 'teste';
const EPG = 'https://epgshare01.online/epgshare01/epg_ripper_BR1.xml.gz';

// Sinopses curtas (escritas para o teste; o M3U não traz nenhuma).
const PLOTS = {
  'Nosferatu': 'O conde Orlok compra uma casa em Wisborg e leva a peste consigo. Clássico do expressionismo alemão.',
  'The Cabinet of Dr. Caligari': 'Um hipnotizador de feira usa um sonâmbulo para cometer crimes numa cidade de cenários tortos.',
  'The Phantom of the Opera': 'Um gênio desfigurado vive sob a Ópera de Paris e se obceca por uma jovem cantora.',
  'The General': 'Buster Keaton é um maquinista que persegue sozinho a locomotiva roubada durante a Guerra Civil.',
  'Sherlock Jr.': 'Um projecionista que sonha ser detetive entra, literalmente, dentro do filme que exibe.',
  'Safety Last!': 'Harold Lloyd escala um prédio para impressionar a namorada, na cena do relógio que virou ícone.',
  'His Girl Friday': 'Um editor tenta impedir que a ex-mulher, sua melhor repórter, largue o jornal para casar.',
  'Nothing Sacred': 'Um repórter transforma em celebridade uma moça que todos acham estar à beira da morte.',
  'Road to Bali': 'Bing Crosby e Bob Hope disputam uma princesa numa ilha dos mares do Sul.',
  'Meet John Doe': 'Uma colunista inventa um homem comum revoltado, e um desempregado é contratado para vivê-lo.',
  'Reefer Madness': 'Filme de alerta dos anos 1930 que virou cult pelo exagero.',
  'Detour': 'Um pianista pede carona pelos EUA e se vê preso numa sequência de azares fatais.',
  'D.O.A.': 'Envenenado e com poucos dias de vida, um contador tenta descobrir quem o matou.',
  'Scarlet Street': 'Um caixa tímido e pintor amador se envolve com uma mulher que o explora.',
  'The Stranger': 'Um investigador caça um criminoso nazista escondido numa pacata cidade americana.',
  'Kansas City Confidential': 'Um ex-presidiário acusado de um assalto investiga os verdadeiros culpados.',
  'The Hitch-Hiker': 'Dois amigos dão carona a um assassino em fuga pelo deserto mexicano.',
  'Le Voyage dans la Lune': 'Astrônomos são disparados por um canhão até a Lua. Georges Méliès, 1902.',
  'Metropolis': 'Numa cidade do futuro dividida entre ricos e operários, um robô ameaça a ordem.',
  'Tears of Steel': 'Em Amsterdã, cientistas tentam salvar o mundo de robôs. Curta aberto da Blender.',
  'Big Buck Bunny': 'Um coelho gigante e gentil dá o troco em três roedores que o provocam.',
  'Elephants Dream': 'Dois personagens exploram uma máquina infinita e estranha. Primeiro filme aberto da Blender.',
  'Sintel': 'Uma jovem procura o filhote de dragão que criou e que foi levado.',
  'Cosmos Laundromat': 'Uma ovelha deprimida recebe uma proposta estranha numa ilha deserta.',
  'Caminandes': 'Koro, uma lhama da Patagônia, enfrenta cercas, estradas e pinguins para comer o que quer.',
  'Superman': 'Os desenhos clássicos dos estúdios Fleischer, de 1941 a 1943.',
  'Flash Gordon': 'O seriado de 1936: Flash, Dale e o dr. Zarkov enfrentam Ming, o Impiedoso, no planeta Mongo.',
};

// ---- lê a lista ----
const lines = fs.readFileSync(listPath, 'utf8').split(/\r?\n/);
const live = [], vod = [], episodes = [];
const attr = (s, k) => (s.match(new RegExp(`${k}="([^"]*)"`)) ?? [])[1] ?? '';
for (let i = 0; i < lines.length; i++) {
  if (!lines[i].startsWith('#EXTINF')) continue;
  const info = lines[i];
  let j = i + 1;
  while (j < lines.length && (lines[j].startsWith('#') || !lines[j].trim())) j++;
  const url = (lines[j] ?? '').trim();
  const name = info.slice(info.lastIndexOf(',') + 1).trim();
  const item = { name, url, group: attr(info, 'group-title') || 'Outros', logo: attr(info, 'tvg-logo'), tvgId: attr(info, 'tvg-id') };
  const ep = name.match(/^(.*?)\s+S(\d+)E(\d+)\s*-?\s*(.*)$/i);
  if (ep) episodes.push({ ...item, series: ep[1], season: +ep[2], episode: +ep[3], title: ep[4] || name });
  else if (/\.(mp4|mkv|avi)(\?|$)/i.test(url) || url.includes('/movie/')) vod.push(item);
  else live.push(item);
  i = j;
}

// ---- monta as seções ----
const cats = (items) => [...new Set(items.map((x) => x.group))].map((g, i) => ({ category_id: String(i + 1), category_name: g, parent_id: 0 }));
const liveCats = cats(live), vodCats = cats(vod), seriesCats = cats(episodes);
const catId = (list, g) => list.find((c) => c.category_name === g).category_id;
const year = (n) => (n.match(/\((\d{4})\)/) ?? [])[1] ?? '';
const plain = (n) => n.replace(/\s*\(\d{4}\)\s*/, '').trim();

const urls = new Map(); // id → endereço real
const liveStreams = live.map((x, i) => {
  const id = 1000 + i; urls.set(String(id), x.url);
  return { num: i + 1, name: x.name, stream_type: 'live', stream_id: String(id), stream_icon: x.logo, epg_channel_id: x.tvgId || null, category_id: catId(liveCats, x.group), tv_archive: 0 };
});
const vodStreams = vod.map((x, i) => {
  const id = 5000 + i; urls.set(String(id), x.url);
  return { num: i + 1, name: x.name, stream_type: 'movie', stream_id: String(id), stream_icon: x.logo, rating: '', category_id: catId(vodCats, x.group), container_extension: 'mp4', added: '1700000000' };
});
const seriesMap = new Map();
for (const e of episodes) {
  if (!seriesMap.has(e.series)) seriesMap.set(e.series, { id: 9000 + seriesMap.size, eps: [], group: e.group, logo: e.logo });
  const s = seriesMap.get(e.series);
  const eid = s.id * 100 + s.eps.length + 1; urls.set(String(eid), e.url);
  s.eps.push({ id: String(eid), episode_num: String(e.episode), season: String(e.season), title: `${e.series} - S${String(e.season).padStart(2, '0')}E${String(e.episode).padStart(2, '0')} - ${e.title}`, container_extension: 'mp4', info: { plot: '', movie_image: e.logo } });
}
const series = [...seriesMap.entries()].map(([name, s]) => ({
  num: s.id, name, series_id: String(s.id), cover: s.logo, plot: PLOTS[name] ?? '', backdrop_path: s.logo ? [s.logo] : [],
  category_id: catId(seriesCats, s.group), rating: '0', releaseDate: name === 'Caminandes' ? '2013-01-01' : name === 'Superman' ? '1941-01-01' : '1936-01-01',
}));

// ---- servidor ----
const send = (res, code, body, type = 'application/json') => { res.writeHead(code, { 'Content-Type': type + '; charset=utf-8' }); res.end(typeof body === 'string' ? body : JSON.stringify(body)); };
http.createServer((req, res) => {
  const u = new URL(req.url, 'http://x');
  const p = u.pathname;
  if (p === '/player_api.php' || p === '/get.php' || p === '/xmltv.php') {
    if (u.searchParams.get('username') !== USER || u.searchParams.get('password') !== PASS) return send(res, 200, { user_info: { auth: 0 } });
    if (p === '/xmltv.php') { res.writeHead(302, { Location: EPG }); return res.end(); }
    if (p === '/get.php') return send(res, 200, fs.readFileSync(listPath, 'utf8'), 'audio/x-mpegurl');
    // API_QUEBRADA=1 imita servidores que entregam o get.php mas bloqueiam a API.
    if (process.env.API_QUEBRADA) return send(res, 403, '<html><body>Acesso bloqueado</body></html>', 'text/html');
    const a = u.searchParams.get('action');
    switch (a) {
      case null: return send(res, 200, { user_info: { username: USER, auth: 1, status: 'Active', exp_date: String(Math.floor(Date.now() / 1000) + 30 * 86400), max_connections: '1', active_cons: '0' }, server_info: { url: 'localhost', port: String(port) } });
      case 'get_live_categories': return send(res, 200, liveCats);
      case 'get_live_streams': return send(res, 200, liveStreams);
      case 'get_vod_categories': return send(res, 200, vodCats);
      case 'get_vod_streams': return send(res, 200, vodStreams);
      case 'get_series_categories': return send(res, 200, seriesCats);
      case 'get_series': return send(res, 200, series);
      case 'get_series_info': {
        const s = [...seriesMap.values()].find((x) => String(x.id) === u.searchParams.get('series_id'));
        if (!s) return send(res, 200, []);
        const bySeason = {}; for (const e of s.eps) (bySeason[e.season] ??= []).push(e);
        return send(res, 200, { info: series.find((x) => x.series_id === String(s.id)), episodes: bySeason });
      }
      case 'get_vod_info': {
        const i = Number(u.searchParams.get('vod_id')) - 5000; const x = vod[i];
        if (!x) return send(res, 200, []);
        return send(res, 200, { info: { plot: PLOTS[plain(x.name)] ?? '', movie_image: x.logo, backdrop_path: x.logo ? [x.logo] : [], releasedate: year(x.name) ? `${year(x.name)}-01-01` : '' }, movie_data: { stream_id: String(5000 + i), name: x.name } });
      }
      default: return send(res, 200, []);
    }
  }
  // /live|movie|series/U/P/{id}.{ext} → endereço real
  const m = p.match(/^\/(live|movie|series)\/([^/]+)\/([^/]+)\/(\d+)\.\w+$/);
  if (m && m[2] === USER && m[3] === PASS && urls.has(m[4])) { res.writeHead(302, { Location: urls.get(m[4]) }); return res.end(); }
  send(res, 404, 'não encontrado', 'text/plain');
}).listen(port, '127.0.0.1', () => console.log(`Xtream de teste em http://127.0.0.1:${port} (usuário ${USER}, senha ${PASS}): ${live.length} canais, ${vod.length} filmes, ${seriesMap.size} séries`));
