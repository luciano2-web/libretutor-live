# LibreTutor Live

Tutor educativo por voz para Android, gratuito y open source. Pegás tu material,
elegís un estilo de tutoría y conversás. Las respuestas se organizan en una
pizarra mientras estudiás.

## Descargar

**[Descargar LibreTutor Live v1.0.0 para Android](downloads/LibreTutor-Live-v1.0.0.apk)**

No hace falta compilarlo. Android puede pedir autorización para instalar
aplicaciones desde el navegador o gestor de archivos que uses.

## Funciones

- Conversación por voz con reconocimiento y lectura en voz alta de Android.
- Preguntas escritas y transcripción visible.
- Pizarra dinámica con ideas clave y pasos.
- Modos socrático, explicador y preparación de examen.
- Respuestas basadas primero en el material pegado por el estudiante.
- API configurable compatible con OpenAI; funciona con OpenRouter, Groq,
  Together, LM Studio, Ollama y servicios equivalentes.
- Sin cuenta, publicidad, analítica ni servidor propio.

## Configurar la API

Abrí ⚙ y completá:

1. URL base, por ejemplo `https://openrouter.ai/api/v1`.
2. Modelo, por ejemplo `openrouter/free` o el modelo que ofrezca tu proveedor.
3. Clave API. Para un servidor local que no use clave, dejala vacía.

La app llama a `POST <URL base>/chat/completions` con el formato de chat de
OpenAI. La clave se guarda solamente en el almacenamiento local de la app. Tus
apuntes y preguntas se envían al proveedor que configures; revisá sus políticas
de privacidad. No pegues contraseñas, datos médicos ni información privada.

### Ollama local

Ollama puede exponer una API compatible con OpenAI. En el emulador Android la
URL habitual es `http://10.0.2.2:11434/v1`; en un teléfono físico usá la IP del
equipo en tu red. La app permite HTTP local para este caso.

## Compilar

Requisitos: JDK 17+, Android SDK 35 y Gradle 8.11.1.

```bash
gradle assembleDebug
```

El proyecto no incluye secretos. Las releases públicas se compilan desde el
código del repositorio y se firman como artefactos Android independientes.

## Diseño e investigación

El producto es una implementación original. Una revisión estática con REA de
bundles públicos de Studley mostró capacidades generales de un tutor en vivo:
micrófono con cancelación de eco, audio de respuesta, eventos de habla, mensajes
escritos, mute y una pizarra sincronizada. Esa revisión no ejecutó el código ni
demostró el comportamiento del servidor. LibreTutor no contiene código, marca,
textos ni recursos gráficos de Studley y usa APIs públicas del sistema Android.

Evidencia local de la revisión: `ev_f165f03a1628cb555fbad8858b8dd31ea07f68899a9f1fa9f91ef12aa134211d`.
La cobertura de REA fue parcial por límites del análisis semántico del bundle
minificado; por eso las decisiones de implementación se documentan como diseño
propio, no como equivalencia interna.

## Seguridad y educación

La IA puede equivocarse. Verificá resultados importantes con tus materiales,
docentes y fuentes confiables. LibreTutor no debe usarse para hacer trampa en
evaluaciones ni para tomar decisiones médicas, legales o financieras.

## Licencia

MIT. Ver [LICENSE](LICENSE).
