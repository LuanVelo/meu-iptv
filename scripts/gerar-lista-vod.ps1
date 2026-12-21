<#
.SYNOPSIS
  Gera uma lista M3U de TESTE com filmes e séries legais, para desenvolver as telas de Filmes/Séries.

.DESCRIPTION
  Só obras que podem ser usadas livremente no Brasil:
    - filmes lançados antes de 1955 (no Brasil, obra audiovisual entra em domínio público
      70 anos após a publicação, Lei 9.610/98 art. 44);
    - filmes abertos da Blender Foundation (Creative Commons BY).
  Vídeos: Internet Archive (archive.org). Pôsteres: Wikimedia Commons (só arquivos livres;
  pôsteres "fair use" da Wikipédia em inglês são ignorados e o app desenha uma arte própria).
  Nada disso vai para o código do app: a lista é gravada em "2 - Files" (fora do repositório).

  Gera dois arquivos:
    lista-teste-vod.m3u       só filmes e séries
    lista-teste-completa.m3u  canais ao vivo da lista pública BR (iptv-org) + filmes e séries
  Os pôsteres achados ficam em cache em "2 - Files\.posters.json" (a Wikipédia limita pedidos).

.EXAMPLE
  .\scripts\gerar-lista-vod.ps1
  Depois sirva a pasta para o emulador:
  node .\scripts\serve-prototipo.mjs "..\2 - Files" 8766   ->  http://10.0.2.2:8766/lista-teste-completa.m3u
#>
param(
    [string]$OutDir = (Join-Path $PSScriptRoot '..\..\2 - Files'),
    [string]$LiveUrl = 'https://iptv-org.github.io/iptv/countries/br.m3u'
)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

# ---- Filmes: identificador no archive.org, título, ano, categoria, página da Wikipédia (pôster) ----
$movies = @(
    @('Nosferatu1922',                              'Nosferatu',                    1922, 'Terror',            'Nosferatu'),
    @('thecabinetofdrcaligari',                     'The Cabinet of Dr. Caligari',  1920, 'Terror',            'The_Cabinet_of_Dr._Caligari'),
    @('ThePhantomOfTheOpera_201612',                'The Phantom of the Opera',     1925, 'Terror',            'The_Phantom_of_the_Opera_(1925_film)'),
    @('TheGeneral_201312',                          'The General',                  1926, 'Comédia',           'The_General_(1926_film)'),
    @('sherlockjr1924_201909',                      'Sherlock Jr.',                 1924, 'Comédia',           'Sherlock_Jr.'),
    @('silent-safety-last',                         'Safety Last!',                 1923, 'Comédia',           'Safety_Last!'),
    @('his_girl_friday',                            'His Girl Friday',              1940, 'Comédia',           'His_Girl_Friday'),
    @('nothingsacred1937',                          'Nothing Sacred',               1937, 'Comédia',           'Nothing_Sacred_(film)'),
    @('RoadToBali1952_201612',                      'Road to Bali',                 1952, 'Comédia',           'Road_to_Bali'),
    @('MeetJohnDoe1941GARYCOOPER',                  'Meet John Doe',                1941, 'Drama',             'Meet_John_Doe'),
    @('reefer_madness1938',                         'Reefer Madness',               1936, 'Drama',             'Reefer_Madness'),
    @('Detour1945_201808',                          'Detour',                       1945, 'Noir',              'Detour_(1945_film)'),
    @('d.-o.-a.-1950',                              'D.O.A.',                       1949, 'Noir',              'D.O.A._(1949_film)'),
    @('Scarlet.Street.194517',                      'Scarlet Street',               1945, 'Noir',              'Scarlet_Street'),
    @('BBOTheStranger1946',                         'The Stranger',                 1946, 'Noir',              'The_Stranger_(1946_film)'),
    @('Kansas_City_Confidential_1952',              'Kansas City Confidential',     1952, 'Noir',              'Kansas_City_Confidential'),
    @('IdaLupinostheHitch-hiker1953',               'The Hitch-Hiker',              1953, 'Noir',              'The_Hitch-Hiker'),
    @('le-voyage-dans-la-lune-1902-georges-melies', 'Le Voyage dans la Lune',       1902, 'Ficção científica', 'A_Trip_to_the_Moon'),
    @('Metropolis1927EnglishVersion',               'Metropolis',                   1927, 'Ficção científica', 'Metropolis_(1927_film)'),
    @('Tears-of-Steel',                             'Tears of Steel',               2012, 'Ficção científica', 'Tears_of_Steel'),
    @('BigBuckBunny_124',                           'Big Buck Bunny',               2008, 'Animação',          'Big_Buck_Bunny'),
    @('ElephantsDream',                             'Elephants Dream',              2006, 'Animação',          'Elephants_Dream'),
    @('Sintel',                                     'Sintel',                       2010, 'Animação',          'Sintel'),
    @('CosmosLaundromatFirstCycle',                 'Cosmos Laundromat',            2015, 'Animação',          'Cosmos_Laundromat')
)

# ---- Séries: cada episódio é um item, ou vários arquivos dentro de um item ----
$series = @(
    @{ name = 'Caminandes'; group = 'Animação'; wiki = 'Caminandes'; items = @('Caminandes1LlamaDrama', 'Caminandes2GranDillama', 'CaminandesLlamigos') },
    @{ name = 'Superman'; group = 'Animação'; wiki = 'Superman_(1941_film)'; filesOf = 'Superman_cartoons' },
    @{ name = 'Flash Gordon'; group = 'Ficção científica'; wiki = 'Flash_Gordon_(serial)'; filesOf = 'flash-gordon-1936-serial' }
)

New-Item -ItemType Directory -Force $OutDir | Out-Null
$utf8 = [Text.UTF8Encoding]::new($false)

# ---- Pôsteres livres (Wikimedia Commons), com cache ----
$cacheFile = Join-Path $OutDir '.posters.json'
$posterCache = @{}
if (Test-Path $cacheFile) { (Get-Content $cacheFile -Raw -Encoding UTF8 | ConvertFrom-Json).PSObject.Properties | ForEach-Object { $posterCache[$_.Name] = $_.Value } }

function Get-Poster($wiki) {
    if (-not $wiki) { return $null }
    if ($posterCache.ContainsKey($wiki)) { return $posterCache[$wiki] }
    $url = $null
    for ($try = 1; $try -le 4; $try++) {
        try {
            Start-Sleep -Milliseconds 1200
            $r = Invoke-RestMethod "https://en.wikipedia.org/api/rest_v1/page/summary/$wiki" -Headers @{ 'User-Agent' = 'meu-iptv-dev/0.1 (lista de teste local)' } -TimeoutSec 30
            $src = $r.originalimage.source
            if ($src -match '/wikipedia/commons/') {
                # Nome do arquivo: em URLs /thumb/ é o penúltimo segmento.
                $path = ($src -split '\?')[0] -split '/'
                $file = if ($path -contains 'thumb') { $path[-2] } else { $path[-1] }
                # Special:FilePath redireciona para uma miniatura de 600 px: leve para a TV.
                $url = "https://commons.wikimedia.org/wiki/Special:FilePath/$file`?width=600"
            }
            break
        } catch {
            if ("$($_.Exception.Message)" -match '429') { Start-Sleep -Seconds (15 * $try); continue }
            break   # página inexistente etc.: fica sem pôster
        }
    }
    $posterCache[$wiki] = $url
    return $url
}

function Get-Meta($id) { Invoke-RestMethod "https://archive.org/metadata/$id" -TimeoutSec 60 }

# Melhor arquivo de vídeo: h.264 > MPEG4 > 512Kb, ignorando versões enormes (> 1,5 GB).
function Select-Video($files) {
    $vids = $files | Where-Object { $_.name -match '\.mp4$' -and ([long]$_.size) -lt 1.5GB }
    foreach ($fmt in 'h.264', 'MPEG4', '512Kb MPEG4') {
        $hit = $vids | Where-Object { $_.format -eq $fmt } | Select-Object -First 1
        if ($hit) { return $hit }
    }
    $vids | Select-Object -First 1
}

function Get-FileUrl($id, $name) {
    $path = ($name -split '/' | ForEach-Object { [uri]::EscapeDataString($_) }) -join '/'
    "https://archive.org/download/$id/$path"
}

# Sem pôster livre, a lista não manda logo: o app desenha a arte (fica melhor que a miniatura de 180 px do archive).
function Format-Entry($tvgId, $name, $logo, $group, $url) {
    $logoAttr = if ($logo) { " tvg-logo=`"$logo`"" } else { '' }
    "#EXTINF:-1 tvg-id=`"$tvgId`"$logoAttr group-title=`"$group`",$name`n$url"
}

$entries = New-Object System.Collections.Generic.List[string]
$skipped = New-Object System.Collections.Generic.List[string]

foreach ($m in $movies) {
    $id, $title, $year, $group, $wiki = $m
    try {
        $meta = Get-Meta $id
        $f = Select-Video $meta.files
        if (-not $f) { $skipped.Add("$title ($id): sem .mp4"); continue }
        $poster = Get-Poster $wiki
        $entries.Add((Format-Entry "ia.$id" "$title ($year)" $poster $group (Get-FileUrl $id $f.name)))
        Write-Host ("  filme  {0,-30} {1,-12} {2}" -f "$title ($year)", $f.format, $(if ($poster) { 'pôster' } else { 'sem pôster' }))
    } catch { $skipped.Add("$title ($id): $($_.Exception.Message)") }
}

foreach ($s in $series) {
    $eps = @()   # cada episódio: id do item, arquivo, título do episódio
    try {
        if ($s.items) {
            foreach ($id in $s.items) {
                $meta = Get-Meta $id; $f = Select-Video $meta.files
                if ($f) { $eps += , @($id, $f.name, ($meta.metadata.title -replace '^.*?:\s*', '')) }
            }
        } else {
            $id = $s.filesOf; $meta = Get-Meta $id
            $meta.files | Where-Object { $_.name -match '\.mp4$' } | Sort-Object name | ForEach-Object {
                $t = [IO.Path]::GetFileNameWithoutExtension($_.name) -replace '^superman[-_]?', '' -replace '^\d+\s*', '' -replace '[_-]', ' ' -replace '\s*\(\d{4}\)', ''
                $t = (Get-Culture).TextInfo.ToTitleCase($t.Trim().ToLower()); if (-not $t) { $t = $s.name }
                $eps += , @($id, $_.name, $t)
            }
        }
    } catch { $skipped.Add("$($s.name): $($_.Exception.Message)") }

    $poster = Get-Poster $s.wiki
    $n = 0
    foreach ($e in $eps) {
        $n++; $id, $file, $epTitle = $e
        $code = 'S01E{0:D2}' -f $n
        $entries.Add((Format-Entry "ia.$id.$n" "$($s.name) $code - $epTitle" $poster $s.group (Get-FileUrl $id $file)))
    }
    Write-Host ("  série  {0,-30} {1} episódios, {2}" -f $s.name, $n, $(if ($poster) { 'pôster' } else { 'sem pôster' }))
}

$posterCache | ConvertTo-Json | ForEach-Object { [IO.File]::WriteAllText($cacheFile, $_, $utf8) }

$vod = "#EXTM3U`n" + ($entries -join "`n") + "`n"
[IO.File]::WriteAllText((Join-Path $OutDir 'lista-teste-vod.m3u'), $vod, $utf8)

$live = (Invoke-WebRequest $LiveUrl -UseBasicParsing -TimeoutSec 60).Content
if ($live -is [byte[]]) { $live = $utf8.GetString($live) }
$full = $live.TrimEnd() + "`n" + ($entries -join "`n") + "`n"
[IO.File]::WriteAllText((Join-Path $OutDir 'lista-teste-completa.m3u'), $full, $utf8)

Write-Host ""
Write-Host "Itens de VOD: $($entries.Count)  ->  $((Resolve-Path $OutDir).Path)"
if ($skipped.Count) { Write-Host "Ficaram de fora:"; $skipped | ForEach-Object { Write-Host "  - $_" } }
