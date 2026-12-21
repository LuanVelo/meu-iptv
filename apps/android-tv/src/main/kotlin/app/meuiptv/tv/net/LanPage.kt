package app.meuiptv.tv.net

/**
 * Página servida pela TV para o celular/PC enviar a lista. Um arquivo só, sem recursos externos
 * (a rede de casa pode não ter internet). Três jeitos: link, arquivo ou colar o conteúdo
 * (no iPhone é o mais fácil quando a lista está num app de notas ou numa mensagem).
 */
internal object LanPage {

    fun html(epg: String): String = TEMPLATE.replace("{{EPG}}", escape(epg))

    private fun escape(s: String) = s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    private val TEMPLATE = """
<!DOCTYPE html>
<html lang="pt-BR">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="color-scheme" content="dark">
<title>Enviar lista · Meu IPTV</title>
<style>
  :root { --bg:#000; --card:#1c1c1e; --field:#2c2c2e; --line:#3a3a3c; --text:#f5f5f7; --dim:#98989d; --green:#30D158; --red:#ff453a; }
  * { box-sizing:border-box; }
  body { margin:0; background:var(--bg); color:var(--text); font:17px/1.4 -apple-system, "Segoe UI", Roboto, system-ui, sans-serif;
         padding:max(28px, env(safe-area-inset-top)) 20px 40px; }
  main { max-width:560px; margin:0 auto; }
  h1 { font-size:30px; line-height:1.15; margin:0 0 8px; letter-spacing:-.02em; }
  .lead { color:var(--dim); margin:0 0 26px; }
  .seg { display:flex; background:var(--card); border-radius:12px; padding:3px; margin-bottom:16px; }
  .seg { flex-wrap:wrap; }
  .seg button { flex:1 1 auto; border:0; background:none; color:var(--dim); font:inherit; font-size:15px; font-weight:600; padding:9px 4px; border-radius:9px; }
  .seg button[aria-selected="true"] { background:var(--field); color:var(--text); }
  .panel { display:none; } .panel.on { display:block; }
  label { display:block; font-size:14px; color:var(--dim); margin:0 0 6px; }
  input[type=url], input[type=text], input[type=password], textarea { width:100%; background:var(--card); color:var(--text); border:1px solid var(--line);
         border-radius:12px; padding:13px 14px; font:inherit; font-size:16px; }
  textarea { min-height:180px; font-family:ui-monospace, Menlo, Consolas, monospace; font-size:13px; resize:vertical; }
  input:focus, textarea:focus { outline:2px solid var(--text); outline-offset:1px; border-color:transparent; }
  .file { display:flex; align-items:center; justify-content:center; text-align:center; min-height:120px; padding:16px;
          border:1.5px dashed var(--line); border-radius:14px; background:var(--card); color:var(--dim); cursor:pointer; }
  .file.has { color:var(--text); border-style:solid; }
  .file input { display:none; }
  .hint { font-size:14px; color:var(--dim); margin:8px 0 0; }
  details { margin:22px 0 0; }
  summary { color:var(--dim); font-size:15px; cursor:pointer; margin-bottom:10px; }
  .send { width:100%; margin-top:26px; border:0; border-radius:14px; background:var(--text); color:#000; font:inherit; font-weight:700; padding:15px; }
  .send:disabled { opacity:.45; }
  .msg { margin-top:16px; min-height:24px; font-weight:600; }
  .msg.ok { color:var(--green); } .msg.err { color:var(--red); }
  .bar { height:4px; border-radius:2px; background:var(--field); margin-top:14px; overflow:hidden; display:none; }
  .bar i { display:block; height:100%; width:0; background:var(--text); transition:width .15s; }
</style>
</head>
<body>
<main>
  <h1>Enviar lista para a TV</h1>
  <p class="lead">A TV carrega a lista assim que receber. Funciona só enquanto a tela "Enviar lista" estiver aberta na TV.</p>

  <div class="seg" role="tablist">
    <button role="tab" aria-selected="true" data-p="link">Link</button>
    <button role="tab" aria-selected="false" data-p="arquivo">Arquivo</button>
    <button role="tab" aria-selected="false" data-p="texto">Colar texto</button>
    <button role="tab" aria-selected="false" data-p="login">Login Xtream</button>
  </div>

  <section class="panel on" id="p-link">
    <label for="url">Link da lista M3U</label>
    <input id="url" type="url" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="http://servidor/lista.m3u">
    <p class="hint">A TV guarda o link e atualiza a lista sozinha a cada 6 horas.</p>
  </section>

  <section class="panel" id="p-arquivo">
    <label class="file" id="drop"><input id="file" type="file" accept=".m3u,.m3u8,audio/x-mpegurl,application/x-mpegurl,text/plain"><span id="fname">Toque para escolher o arquivo .m3u</span></label>
    <p class="hint">No iPhone, o arquivo vem do app Arquivos (iCloud Drive, "No iPhone" ou Downloads). Para mudar a lista depois, envie de novo.</p>
  </section>

  <section class="panel" id="p-texto">
    <label for="txt">Conteúdo da lista</label>
    <textarea id="txt" spellcheck="false" autocapitalize="off" placeholder="#EXTM3U&#10;#EXTINF:-1 tvg-logo=&quot;…&quot; group-title=&quot;…&quot;,Nome&#10;http://…"></textarea>
    <p class="hint">Cole o texto inteiro da lista, começando por #EXTM3U.</p>
  </section>

  <section class="panel" id="p-login">
    <label for="server">Servidor</label>
    <input id="server" type="url" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="http://servidor.com:8080">
    <p class="hint">Às vezes o provedor chama de "DNS" ou "URL" do XCIPTV ou do Smarters.</p>
    <label for="user" style="margin-top:16px">Usuário</label>
    <input id="user" type="text" autocapitalize="off" autocorrect="off" spellcheck="false" autocomplete="off">
    <label for="pass" style="margin-top:16px">Senha</label>
    <input id="pass" type="password" autocomplete="off">
    <p class="hint">Fica só na TV, criptografado. Com o login, filmes e séries vêm com pôster, sinopse e temporadas.</p>
  </section>

  <details id="epgbox">
    <summary>Guia de programação (opcional)</summary>
    <label for="epg">Links XMLTV, separados por vírgula</label>
    <input id="epg" type="text" autocapitalize="off" autocorrect="off" spellcheck="false" value="{{EPG}}" placeholder="http://servidor/epg.xml.gz">
    <p class="hint">Se a lista já indica um guia, pode deixar em branco.</p>
  </details>

  <button class="send" id="send">Enviar para a TV</button>
  <div class="bar" id="bar"><i id="barfill"></i></div>
  <div class="msg" id="msg" role="status"></div>
</main>
<script>
  var mode = 'link';
  var ${'$'} = function (id) { return document.getElementById(id); };
  document.querySelectorAll('.seg button').forEach(function (b) {
    b.onclick = function () {
      mode = b.dataset.p;
      document.querySelectorAll('.seg button').forEach(function (x) { x.setAttribute('aria-selected', x === b); });
      document.querySelectorAll('.panel').forEach(function (p) { p.classList.toggle('on', p.id === 'p-' + mode); });
      ('epgbox').style.display = mode === 'login' ? 'none' : ''; // o Xtream já tem guia próprio
      say('');
    };
  });
  ${'$'}('file').onchange = function () {
    var f = this.files[0];
    ${'$'}('fname').textContent = f ? f.name + ' · ' + (f.size / 1048576).toFixed(1) + ' MB' : 'Toque para escolher o arquivo .m3u';
    ${'$'}('drop').classList.toggle('has', !!f);
  };
  function say(t, cls) { var m = ${'$'}('msg'); m.textContent = t; m.className = 'msg ' + (cls || ''); }

  ${'$'}('send').onclick = function () {
    var epg = ${'$'}('epg').value.trim();
    var xhr = new XMLHttpRequest(), body;
    if (mode === 'login') {
      var server = ('server').value.trim(), user = ('user').value.trim(), pass = ('pass').value;
      if (!server || !user || !pass) return say('Preencha servidor, usuário e senha.', 'err');
      xhr.open('POST', '/api/xtream');
      xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');
      body = 'server=' + encodeURIComponent(server) + '&user=' + encodeURIComponent(user) + '&pass=' + encodeURIComponent(pass);
    } else if (mode === 'link') {
      var url = ${'$'}('url').value.trim();
      if (!/^https?:\/\//i.test(url)) return say('O link precisa começar com http:// ou https://', 'err');
      xhr.open('POST', '/api/link');
      xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');
      body = 'url=' + encodeURIComponent(url) + '&epg=' + encodeURIComponent(epg);
    } else {
      if (mode === 'arquivo') {
        body = ${'$'}('file').files[0];
        if (!body) return say('Escolha o arquivo da lista.', 'err');
      } else {
        body = ${'$'}('txt').value;
        if (body.indexOf('#EXT') < 0) return say('Isso não parece uma lista M3U: falta #EXTM3U.', 'err');
      }
      xhr.open('POST', '/api/arquivo?epg=' + encodeURIComponent(epg));
      xhr.setRequestHeader('Content-Type', 'text/plain; charset=utf-8');
      ${'$'}('bar').style.display = 'block';
      xhr.upload.onprogress = function (e) { if (e.lengthComputable) ${'$'}('barfill').style.width = (100 * e.loaded / e.total) + '%'; };
    }
    ${'$'}('send').disabled = true;
    say('Enviando…');
    xhr.onload = function () {
      ${'$'}('send').disabled = false; ${'$'}('bar').style.display = 'none';
      var r = {}; try { r = JSON.parse(xhr.responseText); } catch (e) {}
      say(r.msg || 'A TV respondeu com um erro.', r.ok ? 'ok' : 'err');
    };
    xhr.onerror = function () {
      ${'$'}('send').disabled = false; ${'$'}('bar').style.display = 'none';
      say('Não deu para falar com a TV. Confira se a tela "Enviar lista" ainda está aberta e se você está no mesmo Wi-Fi.', 'err');
    };
    xhr.send(body);
  };
</script>
</body>
</html>
""".trimIndent()
}
