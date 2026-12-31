> [!CAUTION]
> **⚠️ AVISO DE SEGURIDAD — LEE ESTO ANTES DE INSTALAR**
>
> **Fiesta Mirror duplica la pantalla del móvil en la pantalla del coche, también con el vehículo en movimiento.**
> - Está pensado para que lo use **un acompañante** o para contenido que **no aparte la vista de la carretera** (música, navegación, vídeo para los pasajeros).
> - **El conductor no debe mirar la pantalla, tocar el móvil ni configurar la app mientras conduce.** Hacerlo puede provocar un accidente.
> - Deja la app preparada **antes de arrancar**. Si necesitas cambiar algo, **detente en un lugar seguro**.
> - Reproducir vídeo u otros contenidos que distraigan al conductor puede estar **prohibido** por la legislación de tu país. Tú eres responsable de cumplirla.
> - Este software se ofrece **sin garantía** y no sustituye tu atención ni los sistemas de seguridad del vehículo. Si algo no funciona correctamente, **no lo uses mientras conduces**.

<p align="center">
  <img src="docs/assets/banner.png" alt="Fiesta Mirror: tu Android en el SYNC 3, a pantalla completa y sin deformar" width="100%">
</p>

<h1 align="center">Fiesta Mirror</h1>

<p align="center">
  <b>Convierte la pantalla de tu coche en un segundo monitor de tu Android.</b><br>
  Refleja la pantalla del smartphone en Android Auto: pantalla completa, sin deformar y con vídeo fluido.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-10%2B-3ddc84?logo=android&logoColor=white&style=flat-square" alt="Android 10 o superior">
  <img src="https://img.shields.io/badge/Android_Auto-probado-38bdf8?style=flat-square" alt="Android Auto">
  <img src="https://img.shields.io/badge/SYNC_3.4-Ford_Fiesta-34d399?style=flat-square" alt="Probado en Ford Fiesta SYNC 3.4">
  <img src="https://img.shields.io/badge/licencia-GPL--3.0-fbbf24?style=flat-square" alt="GPL-3.0">
  <img src="https://img.shields.io/badge/versi%C3%B3n-2.2_--_moving.8.4-a78bfa?style=flat-square" alt="Versión 2.2 moving.8.4">
</p>

<p align="center">
  <a href="https://github.com/c0d3xfm/fiesta-mirror/releases/latest"><b>⬇️ Descargar la última versión</b></a>
  ·
  <a href="#-instalación">Instalación paso a paso</a>
  ·
  <a href="#-cómo-funciona">Cómo funciona</a>
  ·
  <a href="#-compilar-desde-el-código">Compilar</a>
</p>

---

## ✨ ¿Qué hace?

**Fiesta Mirror** es una app Android que toma la pantalla de tu móvil y la muestra en la pantalla del coche a través de Android Auto. No necesitas espejos, cables HDMI ni accesorios: solo tu móvil, un cable USB y una unidad con Android Auto.

Está desarrollada y probada a diario en un **Ford Fiesta con SYNC 3.4** (pantalla de 800×480), donde Android Auto solo deja a las apps un área visible de 784×300 px. Fiesta Mirror está pensado precisamente para ese tipo de pantallas: aprovecha hasta el último píxel útil, sin deformar la imagen y manteniendo el vídeo fluido.

| | |
|---|---|
| 📱 **Reflejo en tiempo real** | Duplica la pantalla del móvil (vídeo, juegos, mapas, tus apps) en la pantalla del coche. |
| 🖥️ **Pantalla completa de verdad** | Escalado OpenGL ES 2.0 dentro del área visible real que Android Auto concede a la app, no de la superficie completa. |
| ↔️ **Sin deformar** | Tres modos: **Llenar** (cubre y recorta lo mínimo), **Completo** (se ve todo) y **Estirar**. Se cambian en vivo desde el móvil. |
| ⚡ **Hasta 60 FPS** | Captura adaptativa al tamaño visible y renderizado por frame; el modo **Fluido** solicita 60 FPS y el modo **Estable** 30 FPS. |
| 🚗 **Pensado para la carretera** | Variante que no se pausa al conducir, para que el acompañante o los pasajeros disfruten del contenido. |
| 🔄 **Se adapta sobre la marcha** | Si cambias de modo, de orientación o de resolución, la imagen se recalcula sin reiniciar la sesión. |
| 🔒 **Todo local** | Sin permisos de red ni de archivos. No usa el SDK propietario de Android Auto. Código abierto (GPL-3.0). |
| 🛠️ **Fácil de compilar** | Kotlin + Jetpack Compose + Gradle. Un solo comando y sin dependencias privadas. |

> [!NOTE]
> Las imágenes de este README son **ilustraciones del proyecto**, no capturas reales del salón del coche. La app no está afiliada a Ford, Google ni a los propietarios de Android Auto o SYNC.

## 🖼️ Galería

### De tu bolsillo al coche en 3 pasos

<p align="center">
  <img src="docs/assets/pasos.png" alt="Fiesta Mirror: prepara la captura en el móvil, conecta Android Auto y disfruta a pantalla completa" width="100%">
</p>

### Tres modos de escalado, ajustables en vivo

<p align="center">
  <img src="docs/assets/escalado.png" alt="Modos de escalado de Fiesta Mirror: Completo, Llenar y Estirar" width="100%">
</p>

## 🚀 Instalación

### Requisitos

- Un móvil **Android 10 o superior** (probado en Android 17 / Pixel 9).
- **Android Auto** instalado en el móvil y disponible en la pantalla del coche (probado en un Ford Fiesta con **SYNC 3.4**).
- Un **cable USB de datos** para conectar el móvil al coche. SYNC 3.4 no tiene Android Auto inalámbrico nativo.
- Permiso para instalar apps de fuentes desconocidas.

### 1. Instala la app en el móvil

Descarga el APK desde la página de [**Releases**](https://github.com/c0d3xfm/fiesta-mirror/releases/latest) y ábrelo en el móvil para instalarlo. Si Android te lo pide, activa **Instalar apps desconocidas** para el explorador de archivos o el navegador con el que lo abras.

También puedes instalar por ADB:

```bash
adb install -i com.android.vending -r FiestaMirror-2.2.r3.g976bcd4-moving.8.4-aa-signed.apk
```

> [!IMPORTANT]
> **¿No aparece Fiesta Mirror en Android Auto?** Android Auto solo muestra apps de "plantillas" si vienen de Play Store o si activas las opciones de desarrollador. En Android Auto del coche: **Ajustes → Acerca de** (toca *Versión* 10 veces) → menú de tres puntos → **Ajustes de desarrollador** → activa **Fuentes desconocidas**. Algunos móviles exigen además que la app figure como instalada desde Play (atribución `com.android.vending`); el comando `adb install -i com.android.vending -r ...` de arriba suele bastar. Si aun así no aparece, expulsa el cable, vuelve a conectarlo y reinicia Android Auto.

<details>
<summary><b>Método alternativo con ADB si sigue sin aparecer (usuario avanzado)</b></summary>

En algunos móviles (p. ej. Pixel con Android 17) Android Auto exige que la instalación tenga atribución de Play. Con ADB y el APK copiado al móvil:

```bash
adb push FiestaMirror-2.2.r3.g976bcd4-moving.8.4-aa-signed.apk /sdcard/Download/
adb shell content query --uri content://media/external/file \
  --projection _id:_display_name \
  --where "_display_name='FiestaMirror-2.2.r3.g976bcd4-moving.8.4-aa-signed.apk'"
```

Anota el `_id` que devuelve la consulta y lanza el instalador con atribución de Play (sustituye `<ID>`):

```bash
adb shell am start -n com.google.android.packageinstaller/com.android.packageinstaller.InstallStart \
  -a android.intent.action.INSTALL_PACKAGE \
  -d content://media/external/file/<ID> \
  -t application/vnd.android.package-archive -f 0x10000001 \
  --es android.intent.extra.INSTALLER_PACKAGE_NAME com.android.vending \
  --ez android.intent.extra.NOT_UNKNOWN_SOURCE true \
  --es android.intent.extra.REFERRER_NAME android-app://com.android.vending \
  --ei android.content.pm.extra.INSTALL_REASON 1
```

Acepta la instalación en la pantalla del móvil. Si el APK tiene otro nombre, ajústalo en los tres sitios. Este es el método que hizo que Android Auto mostrara Fiesta Mirror en el Pixel 9 de pruebas.

</details>

### 2. Prepara la captura en el móvil

1. Abre **Fiesta Mirror** en el teléfono.
2. Pulsa **Preparar duplicación** y acepta el aviso de captura de pantalla del sistema.
3. Elige **Pantalla completa** (no una sola app) para duplicar todo lo visible en el móvil.
4. Ajusta las preferencias a tu gusto:

| Ajuste | Recomendación |
|---|---|
| **Escalado en pantalla** | **Llenar** para aprovechar toda la pantalla del coche sin deformar; **Completo** si prefieres ver la imagen entera con franjas. |
| **Fluidez de captura** | **Fluido (60 FPS)** en móviles modernos; **Estable (30 FPS)** si el SYNC o el móvil se calientan o pierden fluidez. |
| **Contenido a duplicar** | **Pantalla completa**. |
| **Start mirroring automatically** | Actívalo para que la captura empiece sola al abrir Fiesta Mirror en Android Auto. |

### 3. Conéctate al coche

1. Conecta el móvil al SYNC por USB y acepta los avisos de Android Auto en el teléfono.
2. En la pantalla del coche, abre el selector de apps de Android Auto y elige **Fiesta Mirror** (icono del coche verde).
3. Si no preparaste la captura antes, aparecerá el diálogo del móvil; acéptalo. En el coche puedes usar **Iniciar** o **Detener** en la barra de acciones.
4. El móvil debe permanecer **desbloqueado** al conceder el permiso de captura. La app mantiene la pantalla encendida mientras duplica.

> [!TIP]
> Si quieres que la imagen ocupe todo el área disponible en un SYNC 3.4, elige **Llenar** y **Fluido (60 FPS)**. En un móvil en vertical, **Llenar** cubre el área horizontal del coche y recorta la parte sobrante; para vídeo o juegos, gira el móvil a horizontal antes de empezar.

## 🔧 Cómo funciona

Fiesta Mirror es un fork de [MirrorMobile](https://github.com/chenxiaolong/MirrorMobile) adaptado para funcionar en movimiento y para aprovechar al máximo pantallas compactas como la del SYNC 3.4:

1. **Captura (`MediaProjection`)** — un `VirtualDisplay` captura la pantalla del móvil al tamaño adecuado. `CaptureSizing` limita el lado largo a 1,5 veces el lado largo del área visible (mínimo 960, máximo 1920 px, dimensiones pares) para no capturar y mover más píxeles de los necesarios.
2. **Puente GL (`MirrorGlRenderer`)** — un hilo OpenGL ES 2.0 dibuja la textura capturada sobre la superficie que Android Auto entrega a la app. `MirrorTransform` calcula la matriz de escala para **Llenar**, **Completo** o **Estirar** contra el rectángulo visible real (`onVisibleAreaChanged`), no contra los 800×480 completos.
3. **Entrada en Android Auto (`DisplayService` / `DisplayScreen`)** — la app se expone como `CarAppService` de categoría `NAVIGATION` con un `NavigationTemplate` y `AppManager.setSurfaceCallback`. Android Auto mantiene la superficie disponible aunque el coche esté en movimiento, y la app se dibuja dentro de ella sin que el host la cubra.
4. **Renderizado por frame** — el renderer solo procesa una textura nueva cuando hay un frame pendiente y publica cada 5 segundos estadísticas en logcat (`Render stats: ... draws/s, ... new frames/s, source=..., target=..., mode=...`).

```
 Móvil (Android)                         Coche (SYNC 3.4 + Android Auto)
┌──────────────────────┐               ┌──────────────────────────────────┐
│ Pantalla del móvil   │  MediaProjection│  NavigationTemplate · superficie │
│  apps · vídeo · UI   │ ──────────────▶ │  ┌────────────────────────────┐  │
│ 522×1176 (vertical)  │  VirtualDisplay │  │  MirrorGlRenderer (GLES 2) │  │
└──────────────────────┘                 │  │  FILL / FIT / STRETCH      │  │
                                         │  │  784×300 visibles          │  │
                                         │  └────────────────────────────┘  │
                                         └──────────────────────────────────┘
```

En un **SYNC 3.4** la superficie de Android Auto mide 800×480 px a 160 dpi, pero la barra superior y la inferior dejan a la app un área visible de **784×300 px**. Fiesta Mirror compone la imagen exactamente en ese rectángulo: con **Llenar**, el vídeo cubre los 784×300 px sin deformarse.

### Diferencias con MirrorMobile

- **Funciona con el coche en movimiento**: se eliminó la dependencia de `CAR_SPEED` y la entrada `CAR_LAUNCHER`; la app queda siempre en el flujo de navegación.
- **Escalado real en el coche**: MirrorMobile conectaba el `VirtualDisplay` directamente a la superficie de Android Auto; aquí pasa por `MirrorGlRenderer` y respeta el área visible real.
- **Captura adaptativa**: menos resolución capturada cuando el área visible es pequeña, lo que reduce el trabajo de CPU/GPU y mejora la fluidez en pantallas de 800×480.
- **Textos en español** en el flujo de captura y en los ajustes propios de Fiesta Mirror (algunas cadenas heredadas de MirrorMobile siguen en inglés).
- **Registro de diagnóstico**: `Surface is available`, `Visible area`, `Render stats` y `Captured content resized` en logcat.

## ⚠️ Limitaciones y notas

- **No hay entrada táctil desde la pantalla del coche.** La superficie de `NavigationTemplate` es de solo vídeo; para interactuar con el móvil hay que hacerlo en el propio teléfono (mejor con el coche detenido o por un acompañante).
- **El móvil debe estar desbloqueado** al iniciar la captura y la app necesita el permiso de notificaciones para mantener el servicio en primer plano.
- **Apps con DRM** (algunas plataformas de vídeo) pueden verse en negro porque Android bloquea su captura. No es un fallo de Fiesta Mirror.
- **Sin audio redirigido**: el sonido sigue saliendo por el móvil o por el Bluetooth del coche, no por el canal de captura de pantalla.
- **La primera vez hay que conceder el permiso de captura en el móvil**; si se revoca o se reinicia el teléfono, hay que volver a prepararlo.
- **Android Auto decide la barra de menús**: la barra inferior (o lateral) y el botón de acción los dibuja el host, no Fiesta Mirror. No se puede cambiar su posición desde la app. En pantallas de 800×480 como la del SYNC 3.4 Android Auto usa la barra inferior compacta.
- **Funciona con Android Auto por cable**. SYNC 3.4 no soporta Android Auto inalámbrico nativo; si usas un adaptador inalámbrico (AAWireless, Motorola MA1, etc.) la app debería funcionar igual, aunque no se ha probado en todas las combinaciones.
- **Probado en un Ford Fiesta con SYNC 3.4 y un Pixel 9 (Android 17)**. En otras unidades Android Auto debería funcionar, pero el área visible y el rendimiento pueden variar.
- **Errores visuales de Android Auto**: los botones, mensajes y transiciones los dibuja el host; pequeños parpadeos o mensajes con retraso son fallos de Android Auto, no de la app.
- **El APK de las releases está firmado con una clave de depuración** (`android-home`, huella SHA-256 `78C4D1AE1FE9FA23201C91259EE164F3FCFF1969EB7E893A66F76052BA0351BB`). Es una build personal, no una app de Google Play. Si te preocupa la cadena de confianza, compila tu propia versión desde el código.

## 🛡️ Seguridad y legalidad

Este proyecto **no promueve ni facilita el uso negligente del coche**. Que la app siga funcionando en movimiento no significa que sea seguro o legal mirar contenido mientras conduces:

- **El conductor debe mantener siempre la atención en la carretera y las manos en el volante.**
- La pantalla debe usarse para contenido **no distractivo** o por los **acompañantes**; para cualquier interacción con el móvil, **detente en un lugar seguro**.
- Las normas sobre pantallas y vídeo en vehículos varían según el país y la comunidad autónoma/estado. **Infórmate y cumple la ley**.
- El software se distribuye **sin garantía de ningún tipo**. Los autores no se hacen responsables de daños, accidentes, multas o sanciones derivadas de su uso.

## 🧱 Compilar desde el código

Requisitos: **JDK 21**, Android SDK con **API 37** y Gradle Wrapper incluido (`gradlew` / `gradlew.bat`).

```bash
# Linux / macOS
./gradlew clean testDebugUnitTest assembleDebug

# Windows
gradlew.bat clean testDebugUnitTest assembleDebug
```

El APK se genera en `app/build/outputs/apk/debug/`. Para una build de release con tu propia clave, exporta las variables que espera `app/build.gradle.kts`:

```bash
export RELEASE_KEYSTORE=/ruta/a/tu-keystore.jks
export RELEASE_KEY_ALIAS=tu_alias
export RELEASE_KEYSTORE_PASSPHRASE=...
export RELEASE_KEY_PASSPHRASE=...
./gradlew clean assembleRelease
```

> [!IMPORTANT]
> Tras tocar clases del paquete `mirror/`, compila siempre con `clean` (`./gradlew clean ...`). Las builds incrementales pueden dejar clases internas de Compose corruptas y provocar `NoSuchFieldError ... $stable` en tiempo de ejecución.

Tests unitarios incluidos: `MirrorTransformTest` (14 pruebas: matrices FIT/FILL/STRETCH) y `CaptureSizingTest` (8 pruebas: tamaño de captura adaptativo).

## 📁 Estructura del proyecto

```
app/src/main/java/com/chiller3/mirrormobile/
├── mirror/
│   ├── DisplayService.kt      # Servicio Car App Library (categoría NAVIGATION)
│   ├── DisplayScreen.kt       # NavigationTemplate, ActionStrip y superficie
│   ├── CaptureService.kt      # Servicio en primer plano + MediaProjection
│   ├── CaptureSizing.kt       # Resolución de captura adaptativa (con tests)
│   ├── MirrorGlRenderer.kt    # Render OpenGL ES 2.0 sobre la superficie del coche
│   ├── MirrorTransform.kt     # Matrices de escala FIT/FILL/STRETCH (con tests)
│   ├── MirrorSurfaceView.kt   # Vista previa en el móvil
│   └── ParkedMirrorActivity.kt
├── settings/                  # Ajustes de la app (Jetpack Compose)
└── ui/                        # Tema y componentes Material 3
app/images/                    # Icono y captura de referencia
docs/assets/                   # Ilustraciones del README
```

## 🤝 Créditos

- **[MirrorMobile](https://github.com/chenxiaolong/MirrorMobile)** de Andrew Gunnerson (`chenxiaolong`): proyecto original en el que se basa este fork. Sin su base de captura, servicio en primer plano y plantillas de Android Auto, Fiesta Mirror no existiría. Licencia GPL-3.0-only.
- Patrón de superficie de navegación en movimiento inspirado en proyectos como [aabrowser-drive](https://github.com/maxteneff/aabrowser-drive) y [Love-Drive](https://github.com/xrvnsp/Love-Drive).
- **[AndroidX Car App Library](https://developer.android.com/jetpack/androidx/releases/car-app)** y **[Jetpack Compose](https://developer.android.com/jetpack/androidx/releases/compose)**, de Google.
- Hecho con cariño para un **Ford Fiesta** y su SYNC 3.4. 🚗💚

## 📄 Licencia

Fiesta Mirror se publica bajo **GNU General Public License v3.0 únicamente** (`GPL-3.0-only`). Consulta [`LICENSE`](LICENSE) para el texto completo.

Al ser un fork de MirrorMobile, conserva los avisos de copyright y licencia originales. Si distribuyes una versión modificada, debes publicar también su código fuente bajo la misma licencia. El APK incluye una copia del código fuente en `assets/archive.tar` para cumplir con la GPL.

---

<p align="center">
  <sub>⚠️ Conduce con responsabilidad. La carretera siempre va primero.</sub>
</p>
