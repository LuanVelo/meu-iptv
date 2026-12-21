# Build e release

## Versão

Uma só versão para todas as plataformas, em `gradle.properties`:

```
APP_VERSION_NAME=0.1.0
APP_VERSION_CODE=1
```

A cada release: aumente `APP_VERSION_CODE` (+1) e ajuste `APP_VERSION_NAME` (semver).

## Debug × release

| | debug | release |
|---|---|---|
| applicationId | `app.meuiptv.tv.debug` | `app.meuiptv.tv` |
| Nome na TV | Meu IPTV (dev) | Meu IPTV |
| Lista de teste pública | sim | não |
| R8 / encolher recursos | não | sim |

Os dois podem ficar instalados juntos na mesma TV.

## Assinatura

Crie uma keystore uma única vez e **guarde fora do git** (perdeu = não atualiza mais o app instalado):

```powershell
keytool -genkeypair -v -keystore meu-iptv-release.jks -alias meuiptv -keyalg RSA -keysize 4096 -validity 10000
```

Depois crie `meu-iptv/keystore.properties` (ignorado pelo git):

```
storeFile=meu-iptv-release.jks
storePassword=...
keyAlias=meuiptv
keyPassword=...
```

Sem esse arquivo, o build de release sai sem assinatura.

## Comandos

```powershell
.\scripts\build-android.ps1            # testes do core + APK debug
.\scripts\build-android.ps1 -Release   # testes do core + APK release
.\scripts\install-android.ps1          # instala e abre no emulador
.\scripts\install-android.ps1 -Tv 192.168.0.50   # instala na TV pela rede
```
