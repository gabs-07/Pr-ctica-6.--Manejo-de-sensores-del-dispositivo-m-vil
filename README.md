# Práctica 6 — Sensores y Bluetooth
### Desarrollo de Aplicaciones Móviles Nativas · ESCOM · IPN

---

## Descripción

Aplicación Android nativa (Kotlin + XML) que implementa los tres ejercicios de la Práctica 6:

| Ejercicio | Módulo | Descripción |
|---|---|---|
| 1 | **Gestor de Archivos** | Navegador de archivos con sensores en tiempo real y autenticación biométrica |
| 2 | **Compartir por Bluetooth** | Envío y recepción de archivos entre dispositivos vía Bluetooth |
| 3 | **Navegador Bluetooth** | Un dispositivo comparte su conexión a Internet con otro a través de Bluetooth |

---

## Requisitos

| Requisito | Versión mínima |
|---|---|
| Android Studio | Hedgehog 2023.1.1 o superior |
| SDK mínimo | Android 8.0 (API 26) |
| SDK objetivo | Android 14 (API 34) |
| Gradle | 8.4 |
| Kotlin | 1.9.22 |

---

## Cómo abrir el proyecto

1. Descomprime el ZIP
2. Abre **Android Studio**
3. Selecciona **Open** → carpeta `P6_FIXED`
4. Espera a que sincronice Gradle (descarga dependencias, ~1–2 min)
5. Conecta un dispositivo físico con **depuración USB activada**
6. Presiona ▶ **Run**

> ⚠️ El emulador **no soporta Bluetooth real**. Los Ejercicios 2 y 3 requieren dos dispositivos físicos.

---

## Permisos que se solicitan en tiempo de ejecución

La app pide los permisos necesarios automáticamente al entrar a cada módulo. Acéptalos todos para el funcionamiento correcto.

| Permiso | Módulo | Para qué sirve |
|---|---|---|
| `BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` | 2 y 3 | Conectar y descubrir dispositivos BT |
| `ACCESS_FINE_LOCATION` | 2 y 3 | Requerido por Android para el scan BT |
| `READ_EXTERNAL_STORAGE` / `READ_MEDIA_*` | 1 y 2 | Leer archivos del dispositivo |
| `USE_BIOMETRIC` | 1 | Autenticación con huella |

---

## Ejercicio 1 — Gestor de Archivos con Sensores

### Cómo usar

1. En la pantalla principal, toca **📁 Ejercicio 1: Gestor de Archivos**
2. Acepta los permisos de almacenamiento
3. Activa/desactiva cada sensor con los toggles de la parte superior
4. Navega por carpetas tocando en ellas
5. Agita el dispositivo para alternar el orden de los archivos (nombre ↔ fecha)
6. Toca **🔒 Carpeta Protegida** para crear/acceder a una carpeta que requiere huella dactilar

### Sensores implementados

| Sensor | Tipo Android | Funcionalidad |
|---|---|---|
| Acelerómetro | `TYPE_ACCELEROMETER` | Muestra X/Y/Z en m/s²; detecta agitación para reordenar archivos |
| Luz ambiental | `TYPE_LIGHT` | Muestra lux con descripción (oscuro → luz solar) |
| Proximidad | `TYPE_PROXIMITY` | Indica si hay un objeto cerca del dispositivo |
| Giroscopio | `TYPE_GYROSCOPE` | Velocidad angular (disponible vía `SensorManagerWrapper`) |
| Magnetómetro | `TYPE_MAGNETIC_FIELD` | Campo magnético en µT |
| Barómetro | `TYPE_PRESSURE` | Presión atmosférica en hPa |

### Autenticación biométrica

- Usa la API `androidx.biometric.BiometricPrompt`
- Compatible con huella dactilar, reconocimiento facial y PIN como fallback
- Si el dispositivo no tiene biometría configurada, el acceso es directo (con aviso)

### Gestión de batería

- Los sensores se registran en `onResume` y se liberan en `onPause`
- Se usa `SENSOR_DELAY_NORMAL` (5 Hz aprox.) para minimizar consumo
- El servicio en segundo plano (`SensorService`) usa notificación de baja prioridad

---

## Ejercicio 2 — Compartir Archivos vía Bluetooth

### Requisito previo

Los dos dispositivos deben estar **emparejados** entre sí antes de usar la app.
Para emparejarlos: `Configuración → Bluetooth → Buscar dispositivos`.

### Rol Servidor (recibe archivos)

1. Abre el Ejercicio 2 en el dispositivo que recibirá
2. Toca **📡 Recibir** — el dispositivo queda en modo escucha
3. Espera a que el cliente se conecte

### Rol Cliente (envía archivos)

1. Abre el Ejercicio 2 en el dispositivo que enviará
2. Toca **🔍 Buscar** para ver dispositivos disponibles
3. Toca el nombre del servidor en la lista para conectarte
4. Una vez conectado (status verde), toca **Seleccionar** para elegir un archivo
5. Toca **Enviar** — verás el progreso en tiempo real
6. Para cancelar durante la transferencia, toca **Cancelar**

### Historial

El historial de transferencias se muestra en la parte inferior con emoji de estado:
`📤 Enviado` · `📥 Recibido` · `🚫 Cancelado` · `❌ Fallido`

### Protocolo de transferencia

```
Cabecera (texto): FILE:<nombre>:<tamaño_bytes>\n
Cuerpo (binario): bytes del archivo en chunks de 4 KB
```

---

## Ejercicio 3 — Navegador Bluetooth

### Concepto

- **Dispositivo A (Servidor)**: tiene Wi-Fi/datos. Descarga páginas web y las comprime con GZIP antes de enviarlas por Bluetooth.
- **Dispositivo B (Cliente)**: **sin Internet**. Recibe el HTML comprimido, lo descomprime y lo muestra en un WebView.

### Requisito previo

Los dos dispositivos deben estar **emparejados** entre sí.

### Configurar el Servidor (Dispositivo A)

1. Desactiva Wi-Fi y datos del Dispositivo B (debe quedar sin Internet)
2. En el Dispositivo A, toca **🌐 Ejercicio 3: Modo Servidor**
3. El servidor inicia automáticamente y muestra "Esperando cliente…"
4. En pantalla verás el log de actividad con cada solicitud procesada y el % de compresión

### Configurar el Cliente (Dispositivo B)

1. Toca **📱 Ejercicio 3: Modo Cliente**
2. Selecciona el Dispositivo A de la lista de emparejados
3. Al conectarse, aparece la interfaz del navegador
4. Escribe una URL en la barra de direcciones y toca **Ir**

### Funcionalidades del navegador

| Función | Descripción |
|---|---|
| Barra de direcciones | Escribe URLs; se agrega `https://` automáticamente si falta |
| ◀ ▶ Historial | Navega entre páginas visitadas en la sesión |
| ⭐ Marcadores | Guarda URLs favoritas en memoria local |
| 🕵️ Incógnito | No guarda el historial de navegación |
| 💾 Ahorro de datos | (disponible para extensión futura) |
| Advertencia HTTP | Muestra aviso ⚠️ en sitios sin HTTPS |

### Protocolo servidor–cliente

```
Cliente → Servidor:  GET:<url>

Servidor → Cliente:  HTTP:<status>:<tamaño_original>:<gzip|plain>\n<body_comprimido>

Error:               ERROR:<mensaje>
```

La compresión GZIP típicamente reduce el contenido entre 60–80%, lo que mejora significativamente la velocidad de transferencia por Bluetooth (≈2 Mbps en BT clásico).

### Caché del servidor

El servidor guarda hasta 20 respuestas en memoria. Si el cliente solicita la misma URL más de una vez, la respuesta se sirve desde caché sin hacer una nueva petición HTTP.

---

## Temas y Apariencia

Desde la pantalla principal puedes cambiar entre dos temas:

| Tema | Color primario | Representa |
|---|---|---|
| 🍷 **Guinda** | `#6D1130` | Instituto Politécnico Nacional |
| 🔵 **Azul** | `#003B6F` | ESCOM |

Ambos temas adaptan automáticamente el modo claro/oscuro usando los qualifiers `res/values-night/`.
El toggle de modo oscuro manual está disponible en la pantalla principal y en el módulo Cliente del Ejercicio 3.

---

## Estructura del proyecto

```
app/src/main/
├── java/com/escom/p6/
│   ├── MainActivity.kt                    # Pantalla principal y selector de tema
│   ├── bluetooth/
│   │   └── BluetoothService.kt            # Servicio foreground BT (RFCOMM)
│   ├── sensors/
│   │   ├── SensorManagerWrapper.kt        # Gestión centralizada de sensores + LiveData
│   │   └── SensorService.kt               # Servicio foreground de sensores
│   └── ui/
│       ├── filemanager/
│       │   ├── FileManagerActivity.kt     # Ejercicio 1
│       │   └── FileAdapter.kt             # RecyclerView de archivos
│       ├── bluetooth/
│       │   ├── BluetoothShareActivity.kt  # Ejercicio 2
│       │   └── BluetoothAdapters.kt       # DeviceAdapter + TransferHistoryAdapter
│       └── browser/
│           ├── BrowserServerActivity.kt   # Ejercicio 3 – Servidor
│           └── BrowserClientActivity.kt   # Ejercicio 3 – Cliente
└── res/
    ├── layout/                            # Todos los layouts en XML (sin Compose)
    ├── values/
    │   ├── colors.xml                     # Paleta IPN Guinda y ESCOM Azul
    │   ├── strings.xml                    # Todos los textos (i18n-ready)
    │   └── themes.xml                     # Tema claro (Guinda y Azul)
    └── values-night/
        └── themes.xml                     # Variante oscura automática
```

---

## Dependencias principales

```gradle
androidx.biometric:biometric:1.1.0          // Autenticación biométrica
com.google.android.material:material:1.11.0 // Componentes Material 3
androidx.lifecycle:lifecycle-livedata-ktx   // LiveData para sensores
androidx.recyclerview:recyclerview:1.3.2    // Listas de archivos y dispositivos
```

---

## Posibles problemas y soluciones

| Problema | Causa probable | Solución |
|---|---|---|
| "Bluetooth no disponible" | Emulador sin BT | Usar dispositivo físico |
| No aparecen dispositivos | No emparejados | Emparejar en Configuración → Bluetooth |
| Biometría pide PIN | No hay huella configurada | Configurar huella en Ajustes → Seguridad |
| "Permiso denegado" | Permiso rechazado | Ir a Ajustes → Apps → P6 → Permisos |
| No carga ninguna página (cliente) | B tiene Internet activo | Desactivar Wi-Fi y datos en Dispositivo B |
| El servidor no responde | Timeout de red | Verificar que A tiene conexión activa |

---

## Publicar en GitHub

### Archivos incluidos en este repo

| Archivo | Descripción |
|---|---|
| `gradlew` / `gradlew.bat` | Wrapper de Gradle — permite compilar **sin instalar Gradle** |
| `gradle/wrapper/gradle-wrapper.properties` | Versión de Gradle a descargar automáticamente |
| `.gitignore` | Excluye `build/`, `.idea/`, `local.properties`, keystores |
| `local.properties.example` | Plantilla — cópiala a `local.properties` con tu ruta de SDK |

### Primer push (repo nuevo)

```bash
cd P6_FIXED
git init
git add .
git commit -m "feat: Práctica 6 ESCOM IPN — Sensores y Bluetooth"
git branch -M main
git remote add origin https://github.com/TU_USUARIO/P6_IPN_ESCOM.git
git push -u origin main
```

### Clonar en otra computadora

```bash
git clone https://github.com/TU_USUARIO/P6_IPN_ESCOM.git
cd P6_IPN_ESCOM
cp local.properties.example local.properties
# Edita local.properties y pon tu ruta de Android SDK
# Luego abre la carpeta en Android Studio → sincroniza Gradle → corre
```

> ⚠️ **Nota sobre `gradle-wrapper.jar`**: Si al clonar aparece error de wrapper,
> abre Android Studio → `File → Project Structure → Project` y haz clic en
> **"Gradle Settings"** → **"Generate Wrapper"**. Se genera automáticamente.


---

## Autores

Práctica desarrollada para la unidad de aprendizaje **Desarrollo de Aplicaciones Móviles Nativas**
Ingeniería en Sistemas Computacionales — Plan 2020
**ESCOM · IPN**
