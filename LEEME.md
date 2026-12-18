# Oráculo · asistente para Android

Un asistente de voz en español, negro y dorado, con el cuervo de tres patas como emblema.
Funciona sin internet para casi todo y sin inteligencia artificial: entiende frases fijas
dichas con tus propias palabras.

Requisitos: Android 11 o más nuevo.

---

## Cómo obtener la app (sin saber programar)

La forma más fácil es que GitHub la compile gratis por ti.

1. Crea una cuenta gratis en **github.com** (mejor desde una computadora).
2. Arriba a la derecha toca **+ → New repository**. Ponle de nombre `Oraculo` y toca **Create repository**.
3. En la página nueva toca **uploading an existing file**.
4. Descomprime `Oraculo.zip` en tu computadora y **arrastra todo el contenido de la carpeta**
   (incluida la carpeta `.github`) a la página. Toca **Commit changes**.
   - Si no ves la carpeta `.github`, activa “Mostrar archivos ocultos” en tu computadora.
5. Ve a la pestaña **Actions**. Verás “Compilar Oraculo” trabajando (tarda unos 5 minutos).
   Si te pide activar Actions, toca el botón verde para activarlas.
6. Cuando tenga un check verde, entra en él y baja hasta **Artifacts → Oraculo-APK**. Descárgalo.
7. Pasa el archivo `app-debug.apk` a tu celular (por Drive, cable o WhatsApp a ti mismo) y ábrelo.
   Android te pedirá permitir “instalar apps desconocidas”: acéptalo para esa vez.

Otra opción: abrir la carpeta con **Android Studio** y tocar ▶ Run con el celular conectado.

---

## Primeros pasos en el celular

Abre Oráculo y toca el engranaje de arriba (**Permisos**). Activa lo que quieras:

| Permiso | Para qué sirve |
|---|---|
| Micrófono | Escucharte |
| Contactos | Mandar WhatsApp y llamar por nombre |
| Ajustes del sistema | Brillo y rotación |
| No molestar | Modo silencio y no molestar |
| Archivos y fotos | Ordenar fotos y descargas, cambiar el fondo |
| Accesibilidad | Tocar “Enviar” por ti, capturas, bloquear pantalla |

En el mismo lugar puedes cambiar la voz, quitar o poner el eco y fijar tu código de país (Perú = 51).

---

## Qué le puedes decir

**Mensajes y apps**
- “Manda a Mamá: llego en 20 minutos” · “Dile a Juan que ya voy”
- “Llama a Pedro”
- “Abre Instagram” · “Abre CapCut” · “Abre Canva” · “Abre Spotify”
- “Comparte mi última foto en Instagram” · “Edita mi último video en CapCut” · “Manda mi última foto a Canva”
- “Busca recetas de ceviche” · “Busca música relajante en YouTube”

**Organización**
- “Pon una alarma a las 6 y media” · “Temporizador de 10 minutos”
- “Crea una reunión llamada Proyecto mañana a las 9”
- “Anota comprar pan” · “Lee mis notas” · “Borra mis notas”

**Celular**
- “Sube el brillo” · “Brillo al 30” · “Brillo automático”
- “Volumen al máximo” · “Baja el volumen del timbre”
- “Enciende la linterna” · “Apaga la linterna”
- “Pon modo silencio” · “Modo vibración” · “Activa no molestar”
- “Cambia el fondo por una foto al azar” · “Cambia el fondo de bloqueo”
- “Bloquea la rotación” · “¿Cuánta batería tengo?” · “¿Qué hora es?”
- “Toma una captura de pantalla” · “Bloquea la pantalla”

**Archivos** (siempre te pregunta antes, y nunca borra nada)
- “Ordena mis fotos por mes” → carpetas en `Pictures/Oraculo`
- “Ordena mis descargas” → Imágenes, Videos, Documentos, Apps…
- “Busca archivos repetidos” → las copias van a `Oraculo/Papelera`
- “¿Qué ocupa más espacio?”

Puedes encadenar órdenes: “Baja el brillo y luego abre WhatsApp”.

---

## Lo que Android no permite (y cómo lo resuelve Oráculo)

- **Wi-Fi, Bluetooth, datos y modo avión**: Android no deja que ninguna app los cambie sola.
  Oráculo te abre el interruptor para que lo toques.
- **WhatsApp**: deja el mensaje escrito y tú tocas Enviar. Si activas Accesibilidad y
  “Enviar WhatsApp solo”, Oráculo lo toca por ti.
- **Instagram, CapCut y Canva** no permiten que otra app las maneje por dentro: Oráculo las abre
  y les entrega tu foto o video para que sigas ahí.
- **Escuchar siempre (“Oye Oráculo”)**: no está incluido porque gasta mucha batería.
  Puedes poner Oráculo como asistente del celular para abrirlo al mantener presionado Inicio
  (Permisos → Usar como asistente).

## Estructura del código

- `MainActivity.kt` – pantallas, micrófono y permisos
- `Motor.kt` – entiende las frases y decide qué hacer
- `Texto.kt` – números, horas y fechas dichas en español
- `Voz.kt` – voz femenina grave y lenta con eco
- `Sistema.kt` – brillo, volumen, linterna, fondo, rotación
- `Apps.kt` – WhatsApp, Instagram, CapCut, Canva, calendario, alarmas
- `Archivos.kt` – ordenar fotos, descargas y repetidos
- `OraculoAccesibilidad.kt` – tocar botones por ti
