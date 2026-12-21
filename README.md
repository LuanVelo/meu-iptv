# Meu IPTV

Player IPTV para **Android TV, Google TV e Fire TV**, com interface no estilo Apple TV e feito para ser usado só com o controle remoto.

![Filmes: destaque no topo e prateleiras por categoria](docs/img/filmes.jpg)

| Detalhe da série com episódios | Busca com teclado na tela |
|---|---|
| ![Detalhe de série](docs/img/serie.jpg) | ![Busca](docs/img/busca.jpg) |

<sub>Imagens com a lista de teste do projeto: filmes em domínio público e "Caminandes" e "Tears of Steel" © Blender Foundation (CC BY).</sub>

O app **não traz nenhum canal, filme ou lista**. Você usa a sua própria fonte, que deve ser **legal**:

- link **M3U / M3U8** (inclusive links `get.php` de painel), ou
- login **Xtream Codes** (servidor, usuário e senha), que traz pôsteres, sinopses e temporadas.

## O que tem

- **Início**, **Ao vivo** (categorias, guia de programação e prévia do canal), **Filmes** e **Séries** (prateleiras, detalhe e episódios), **Buscar** (sem acento, com teclado na tela) e **Ajustes**.
- Continuar assistindo, Minha lista e canais favoritos.
- Player com escolha de **áudio e legenda** (↓ no filme, OK no canal ao vivo).
- **Configuração pelo celular**: em Ajustes › Enviar lista, abra o endereço ou o QR code mostrado na TV e cole o link.
- A lista fica salva na TV e se atualiza sozinha a cada 6 horas.

## Instalar na TV (Google TV / Android TV)

O instalador fica em [Releases](https://github.com/LuanVelo/meu-iptv/releases/latest). Link direto da versão atual:

```
https://github.com/LuanVelo/meu-iptv/releases/download/v0.1.0/meu-iptv-0.1.0.apk
```

### Jeito 1: só com a TV, pelo app Downloader (sem computador)

1. **Ative o modo desenvolvedor:** Configurações › Sistema › Sobre › clique **7 vezes** em "Build do sistema operacional Android TV" até aparecer "Você é um desenvolvedor".
2. Na **Play Store da TV**, instale o app **Downloader** (ícone laranja, de AFTVnews).
3. **Libere a instalação pelo Downloader:** Configurações › Apps › Segurança e restrições › **Fontes desconhecidas** › ative **Downloader**.
   No Google TV o caminho pode ser Configurações › Privacidade › Segurança e restrições.
4. Abra o Downloader, digite o link direto acima e confirme. Quando terminar, toque em **Instalar**.
5. O app aparece como **Meu IPTV** em "Seus apps". Depois de instalar, dá para apagar o arquivo baixado no próprio Downloader.

### Jeito 2: pelo computador, na mesma rede Wi-Fi

1. Na TV, ative o modo desenvolvedor (passo 1 acima) e, em Configurações › Sistema › **Opções do desenvolvedor**, ligue **Depuração USB** ou **Depuração por Wi-Fi**.
2. No computador, baixe o APK e o [Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools).
3. Veja o IP da TV (Configurações › Rede) e rode:

   ```powershell
   adb connect IP_DA_TV:5555
   adb install meu-iptv-0.1.0.apk
   ```

   Na primeira vez, a TV pergunta "Permitir depuração?": marque "Sempre permitir" e confirme.

   Se a TV só tiver **Depuração por Wi-Fi** (Android 11+), antes pareie uma vez: em Depuração por Wi-Fi › "Parear com código", rode `adb pair IP:PORTA` com o IP e a porta dessa tela, digite o código, e depois use `adb connect` com o IP e a porta da tela principal da Depuração por Wi-Fi.

### Fire TV

Mesmo Jeito 1: o Downloader está na loja da Amazon e a liberação fica em Configurações › Minha Fire TV › Opções do desenvolvedor › Instalar apps desconhecidos.

### Atualizar

Baixe o APK da versão nova e instale por cima, pelo mesmo caminho. A lista, os favoritos e o "continuar assistindo" são mantidos.

## Primeira configuração

1. Abra o **Meu IPTV** e escolha **Enviar pelo celular**.
2. No celular (no mesmo Wi-Fi), leia o QR code da tela ou abra o endereço mostrado (`meuiptv.local:8080` ou o IP da TV).
3. Cole o link M3U ou preencha o login Xtream e envie. A TV carrega a lista sozinha.

Dá para trocar a lista depois em **Ajustes › Enviar lista pelo celular ou computador**.

## Compilar

Requisitos: JDK 17 e Android SDK (API 35).

```powershell
.\gradlew :packages:core:test              # testes da lógica
.\gradlew :apps:android-tv:assembleDebug   # APK de desenvolvimento
.\scripts\install-android.ps1 -Tv IP_DA_TV # instala na TV pela rede
```

Para a versão final (`assembleRelease`) é preciso uma chave de assinatura própria: veja [docs/release.md](docs/release.md).

## Estrutura

```
apps/android-tv/   app Android TV (Kotlin, Compose for TV, Media3/ExoPlayer, Room, Coil)
packages/core/     lógica em Kotlin puro: M3U, Xtream, XMLTV, busca (com testes)
docs/              arquitetura, formato M3U, release
scripts/           build, instalação e servidores de teste
```
