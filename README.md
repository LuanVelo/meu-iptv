# Meu IPTV

Player IPTV para **Android TV, Google TV e Fire TV**, com interface no estilo Apple TV e feito para ser usado só com o controle remoto.

O app **não traz nenhum canal, filme ou lista**. Você usa a sua própria fonte, que deve ser **legal**:

- link **M3U / M3U8** (inclusive links `get.php` de painel), ou
- login **Xtream Codes** (servidor, usuário e senha), que traz pôsteres, sinopses e temporadas.

## O que tem

- **Início**, **Ao vivo** (categorias, guia de programação e prévia do canal), **Filmes** e **Séries** (prateleiras, detalhe e episódios), **Buscar** (sem acento, com teclado na tela) e **Ajustes**.
- Continuar assistindo, Minha lista e canais favoritos.
- Player com escolha de **áudio e legenda** (↓ no filme, OK no canal ao vivo).
- **Configuração pelo celular**: em Ajustes › Enviar lista, abra o endereço ou o QR code mostrado na TV e cole o link.
- A lista fica salva na TV e se atualiza sozinha a cada 6 horas.

## Instalar na TV

1. Na TV, ative o modo desenvolvedor (Ajustes › Sistema › Sobre › clique 7 vezes em "Build") e ligue a **depuração USB/rede**.
2. Num PC na mesma rede, com o [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools):

   ```powershell
   adb connect IP_DA_TV:5555
   adb install meu-iptv.apk
   ```

   Aceite o aviso "Permitir depuração?" na TV.

Também dá para instalar o APK com apps como Downloader (Fire TV) ou um gerenciador de arquivos, liberando "fontes desconhecidas".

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
