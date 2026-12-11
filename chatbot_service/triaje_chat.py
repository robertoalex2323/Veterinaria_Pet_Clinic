"""
Triaje conversacional del chat (POST /chat).

- Extrae del mensaje los datos que cambian la urgencia: frecuencia del vomito/diarrea (una vez o
  persistente), si la mascota tiene fuerzas para caminar, si fue un golpe/accidente o una
  enfermedad, desde cuando ocurre, especie y edad.
- Decide que preguntas faltan antes de clasificar (una sola ronda por episodio).
- Reglas clinicas que SOLO suben la prioridad (igual que la capa de signos vitales): el modelo de
  ML o Gemini nunca pueden dejar en nivel bajo un caso con estos signos.

Funciones puras (sin Flask ni modelo) para poder probarlas por separado. Los textos de entrada ya
vienen normalizados (minusculas y sin tildes, ver app.normalize_text).
"""

import re

# Orden de los niveles de triaje (igual que NIVELES_TRIAJE en app.py): 1 = mas urgente.
EMERGENCIA_CRITICA, URGENCIA_ALTA, PRIORIDAD_MEDIA, CONSULTA_GENERAL = 1, 2, 3, 4

MAX_PREGUNTAS = 4

# ---------------------------------------------------------------------------------------------
# Especie: misma clasificacion que usa el modelo (ml_features.ESPECIES), por palabra exacta para
# no confundir "avena" con Ave o "cansado" con Perro.
# ---------------------------------------------------------------------------------------------
_PALABRAS_ESPECIE = {
    "Perro": ("perro", "perra", "perrito", "perrita", "canino", "canina"),
    "Gato": ("gato", "gata", "gatito", "gatita", "felino", "felina", "michi", "michito"),
    "Conejo": ("conejo", "coneja", "conejito", "conejita", "gazapo"),
    "Ave": ("ave", "loro", "lora", "lorito", "periquito", "perico", "perica", "canario", "cacatua",
            "agapornis", "pajaro", "pajarito", "paloma", "gallina", "cotorra", "guacamayo"),
    "Exotico": ("hamster", "hamstercito", "cobayo", "cobaya", "cuy", "cuycito", "huron", "tortuga",
                "tortuguita", "iguana", "reptil", "serpiente", "culebra", "erizo", "chinchilla",
                "raton", "ratoncito", "rata", "gecko", "roedor", "exotico", "exotica"),
}
_INDICE_ESPECIE = {palabra: especie for especie, palabras in _PALABRAS_ESPECIE.items() for palabra in palabras}

NOMBRE_ESPECIE = {"Perro": "perro", "Gato": "gato", "Conejo": "conejo", "Ave": "ave", "Exotico": "mascota exotica"}


def detectar_especie(texto):
    """Especie del modelo ("Perro", "Gato", "Ave", "Conejo", "Exotico") o "" si no se menciona."""
    for palabra in re.findall(r"[a-z]+", texto):
        candidatos = (palabra, palabra[:-1] if palabra.endswith("s") else None,
                      palabra[:-2] if palabra.endswith("es") else None)
        for candidato in candidatos:
            if candidato and candidato in _INDICE_ESPECIE:
                return _INDICE_ESPECIE[candidato]
    # "cachorro" casi siempre es un perro, pero solo si no se nombro otra especie
    if re.search(r"\bcachorr[oa]s?\b", texto):
        return "Perro"
    return ""


# ---------------------------------------------------------------------------------------------
# Datos del relato
# ---------------------------------------------------------------------------------------------
_NUMEROS = {"un": 1, "una": 1, "uno": 1, "dos": 2, "tres": 3, "cuatro": 4, "cinco": 5, "seis": 6,
            "siete": 7, "ocho": 8, "nueve": 9, "diez": 10, "unos": 2, "unas": 2, "varios": 2,
            "varias": 2, "pocos": 2, "pocas": 2, "medio": 0.5, "media": 0.5}
_NUM = r"(\d+(?:[.,]\d+)?|" + "|".join(_NUMEROS) + r")"


def _a_numero(texto):
    texto = texto.replace(",", ".")
    try:
        return float(texto)
    except ValueError:
        return float(_NUMEROS.get(texto, 1))


RE_DIGESTIVO = re.compile(r"\b(vomit\w*|devuelve|devolvio|diarre\w*|heces (liquidas|blandas)|caca (liquida|aguada|blanda))\b")
RE_VOMITO = re.compile(r"\b(vomit\w*|devuelve|devolvio)\b")
RE_DIARREA = re.compile(r"\b(diarre\w*|heces (liquidas|blandas)|caca (liquida|aguada|blanda))\b")
RE_SANGRE = re.compile(r"\bsangr\w*")
RE_NO_COME = re.compile(r"\b(no (quiere )?come|no (quiere )?comer|sin apetito|no hace (heces|caca|popo|bolitas))\b")
RE_DOLOR = re.compile(r"\b(dolor\w*|duele|cojea\w*|renguea\w*|herid\w*|lastim\w*|se queja|llora|temblor\w*|decaid\w*|debil)\b")

_PERSISTENTE = (
    r"mas de (una|1|dos|2) (vez|veces)", r"varias veces", r"muchas veces", r"sin parar", r"no para",
    r"cada rato", r"todo el dia", r"toda la (noche|manana|tarde)", r"persistent\w*", r"constant\w*",
    r"continu\w*", r"repetid\w*", r"seguido", r"sigue (vomitando|con|igual)",
    r"no deja de", r"cada (hora|\d+ (minutos|horas))",
    r"\b([3-9]|\d{2,}|tres|cuatro|cinco|seis|siete|ocho|nueve|diez) veces",
)
_VARIAS = (r"\b(2|dos) veces", r"otra vez", r"de nuevo")
_UNICA = (r"\buna (sola )?vez\b", r"\b1 vez\b", r"\bsolo una\b", r"\buna sola\b")

_NO_CAMINA = (
    r"no (puede|quiere|logra) (caminar|andar|pararse|levantarse|moverse|ponerse de pie)",
    r"no (camina|anda|se levanta|se para|se mueve|se sostiene|se puede (parar|levantar|mover))",
    r"no tiene fuerzas?", r"sin fuerzas?", r"arrastra", r"paraliz\w*", r"se cae al (caminar|pararse)",
    r"no apoya (ninguna|las) patas",
)
_COJEA = (r"\bcojea\w*", r"\brenguea\w*", r"no apoya (la|una) pata", r"camina (raro|mal|con dificultad)")
_CAMINA_BIEN = (
    r"(si|todavia|aun|puede) (camina|anda)", r"camina (bien|normal)", r"anda (bien|normal)",
    r"(si )?puede caminar", r"tiene fuerzas?", r"esta activ[oa]", r"juega", r"se mueve (bien|normal)",
    r"no cojea",
)

_SIN_GOLPE = (r"no (se )?(golpeo|cayo|lastimo)", r"no fue (un |por )?(golpe|caida|accidente)",
              r"sin (golpe|caida|accidente)", r"ningun (golpe|accidente)", r"nada de golpe",
              r"empezo solo", r"sin causa", r"no se (por que|que paso)")
_GOLPE = (r"golpe\w*", r"\bse cayo\b(?! el pelo)", r"\bcayo de\b", r"\bcaida\b(?! del? (pelo|pelaje))",r"atropell\w*", r"accidente",
          r"lo pisaron", r"la pisaron", r"pisad[oa]", r"mordid[oa]", r"lo mordio", r"la mordio",
          r"pelea\w*", r"se lastimo", r"se (tiro|lanzo) de")
_INGESTA = (r"comio (algo|basura|un|una|hueso|veneno|chocolate)", r"se comio", r"trago", r"ingirio",
            r"se trago", r"comio algo")

_DURACION = re.compile(
    r"\b(?:hace|desde hace|lleva|llevamos|durante|por)\s+" + _NUM + r"\s+(minutos?|horas?|dias?|semanas?|mes(?:es)?)\b"
    r"|\b" + _NUM + r"\s+(horas?|dias?|semanas?)\s+(?:asi|con|sin|que)\b"
)
_HORAS_UNIDAD = {"minuto": 1 / 60, "hora": 1, "dia": 24, "semana": 168, "mes": 720}
_DURACION_FIJA = (
    (r"desde (antier|anteayer)", 48), (r"desde (ayer|anoche)", 24), (r"desde (hoy|esta manana|esta tarde|la manana)", 4),
    (r"hace (un rato|poco|unos minutos)", 1), (r"\brecien\b", 1),
)
_EDAD = re.compile(r"\b" + _NUM + r"\s+(anos?|meses|mes)\b(?!\s+(?:asi|con|sin))")
_EDAD_EXCLUIR = re.compile(r"(hace|desde|lleva|llevamos|durante|por|hasta)\s*$")
_JOVEN = re.compile(r"\b(cachorr\w*|bebe|recien nacid\w*|de semanas|semanas de (vida|nacid\w*))\b")


def _algun(patrones, texto):
    return any(re.search(p, texto) for p in patrones)


def extraer_hechos(texto, ultimas_preguntas=()):
    """
    Datos del triaje presentes en el texto normalizado. Solo incluye las claves encontradas:
    frecuencia ("unica" | "varias" | "persistente"), movilidad ("normal" | "cojea" | "no_camina"),
    causa ("trauma" | "ingesta" | "enfermedad"), duracion_horas (float), edad (anios), joven (bool).
    """
    hechos = {}

    if _algun(_PERSISTENTE, texto):
        hechos["frecuencia"] = "persistente"
    elif _algun(_VARIAS, texto):
        hechos["frecuencia"] = "varias"
    elif _algun(_UNICA, texto):
        hechos["frecuencia"] = "unica"

    if _algun(_NO_CAMINA, texto):
        hechos["movilidad"] = "no_camina"
    elif _algun(_COJEA, texto) and not re.search(r"no cojea", texto):
        hechos["movilidad"] = "cojea"
    elif _algun(_CAMINA_BIEN, texto):
        hechos["movilidad"] = "normal"

    if _algun(_SIN_GOLPE, texto):
        hechos["causa"] = "enfermedad"
    elif _algun(_GOLPE, texto):
        hechos["causa"] = "trauma"
    elif _algun(_INGESTA, texto):
        hechos["causa"] = "ingesta"

    horas = None
    for patron, valor in _DURACION_FIJA:
        if re.search(patron, texto):
            horas = valor
            break
    duracion = _DURACION.search(texto)
    if duracion:
        cantidad = duracion.group(1) or duracion.group(3)
        unidad = (duracion.group(2) or duracion.group(4)).rstrip("s")
        unidad = "mes" if unidad.startswith("mes") else unidad
        horas = _a_numero(cantidad) * _HORAS_UNIDAD[unidad]
    if horas is not None:
        hechos["duracion_horas"] = horas

    for edad in _EDAD.finditer(texto):
        if _EDAD_EXCLUIR.search(texto[:edad.start()]):
            continue
        valor = _a_numero(edad.group(1))
        hechos["edad"] = valor / 12 if edad.group(2).startswith("mes") else valor
        break
    if _JOVEN.search(texto) or ("edad" in hechos and hechos["edad"] < 1):
        hechos["joven"] = True

    # Respuesta corta ("si", "no", "una sola") a la unica pregunta que se hizo
    if len(ultimas_preguntas) == 1:
        corto = texto.strip(" .!?¿¡")
        si = re.fullmatch(r"(si|sip|claro|asi es|correcto)( .*)?", corto) is not None
        no = re.fullmatch(r"no( .*)?", corto) is not None
        pregunta = ultimas_preguntas[0]
        if pregunta == "movilidad" and "movilidad" not in hechos and (si or no):
            hechos["movilidad"] = "normal" if si else "no_camina"
        if pregunta == "causa" and "causa" not in hechos and no:
            hechos["causa"] = "enfermedad"

    return hechos


def combinar_hechos(actuales, nuevos):
    """Los datos nuevos reemplazan a los anteriores (el tutor puede corregir o la mascota empeorar)."""
    combinados = dict(actuales)
    for clave, valor in nuevos.items():
        if valor is not None:
            combinados[clave] = valor
    return combinados


# ---------------------------------------------------------------------------------------------
# Preguntas
# ---------------------------------------------------------------------------------------------
PREGUNTAS = {
    "frecuencia": "Los vomitos o la diarrea, ¿fueron una sola vez o se repiten / siguen pasando?",
    "movilidad": "¿Tiene fuerzas para caminar y levantarse con normalidad?",
    "causa": "¿Pudo deberse a un golpe, caida o algo que comio, o empezo sin causa aparente?",
    "especie": "¿Que animal es (perro, gato, conejo, ave u otro)?",
    "edad": "¿Que edad tiene aproximadamente?",
    "duracion": "¿Desde cuando esta asi?",
}


def preguntas_faltantes(hechos, especie, texto):
    """Claves de PREGUNTAS que aun no se conocen, por prioridad clinica (maximo MAX_PREGUNTAS)."""
    faltan = []
    if RE_DIGESTIVO.search(texto) and "frecuencia" not in hechos:
        faltan.append("frecuencia")
    if "movilidad" not in hechos:
        faltan.append("movilidad")
    if "causa" not in hechos:
        faltan.append("causa")
    if not especie:
        faltan.append("especie")
    if "edad" not in hechos and not hechos.get("joven"):
        faltan.append("edad")
    if "duracion_horas" not in hechos:
        faltan.append("duracion")
    return faltan[:MAX_PREGUNTAS]


# ---------------------------------------------------------------------------------------------
# Reglas que suben la prioridad
# ---------------------------------------------------------------------------------------------
def evaluar_reglas(hechos, especie, texto, es_emergencia=False):
    """
    Devuelve (orden minimo de urgencia o None, motivos legibles). Solo sirve para subir la
    prioridad: un orden 2 significa "al menos Urgencia alta".
    """
    reglas = []   # (orden, motivo)
    digestivo = RE_DIGESTIVO.search(texto) is not None
    vomito_y_diarrea = RE_VOMITO.search(texto) is not None and RE_DIARREA.search(texto) is not None
    sangre = RE_SANGRE.search(texto) is not None
    no_come = RE_NO_COME.search(texto) is not None
    movilidad = hechos.get("movilidad")
    causa = hechos.get("causa")
    frecuencia = hechos.get("frecuencia")
    horas = hechos.get("duracion_horas")
    joven = hechos.get("joven") or (hechos.get("edad") is not None and hechos["edad"] < 1)

    if es_emergencia:
        reglas.append((EMERGENCIA_CRITICA, "describe signos de emergencia"))

    if movilidad == "no_camina":
        if causa == "trauma":
            reglas.append((EMERGENCIA_CRITICA, "no puede caminar ni levantarse despues de un golpe o accidente"))
        else:
            reglas.append((URGENCIA_ALTA, "no tiene fuerzas para caminar o levantarse"))

    if causa == "trauma":
        if movilidad == "cojea" or sangre:
            reglas.append((URGENCIA_ALTA, "golpe o accidente con cojera o sangrado"))
        else:
            reglas.append((PRIORIDAD_MEDIA, "fue por un golpe o accidente (puede haber lesiones internas)"))

    if digestivo:
        if frecuencia == "persistente":
            reglas.append((URGENCIA_ALTA, "vomitos o diarrea persistentes (riesgo de deshidratacion)"))
        elif frecuencia == "varias":
            reglas.append((PRIORIDAD_MEDIA, "vomitos o diarrea repetidos"))
        if sangre:
            reglas.append((URGENCIA_ALTA, "vomitos o diarrea con sangre"))
        if joven:
            reglas.append((URGENCIA_ALTA, "mascota joven con signos digestivos (se deshidrata rapido)"))
        if vomito_y_diarrea:
            reglas.append((PRIORIDAD_MEDIA, "vomitos y diarrea a la vez"))
        if causa == "ingesta":
            reglas.append((PRIORIDAD_MEDIA, "pudo haber comido algo indebido"))
        if horas is not None and horas >= 48:
            reglas.append((URGENCIA_ALTA, "lleva 2 dias o mas con signos digestivos"))
        elif horas is not None and horas >= 24:
            reglas.append((PRIORIDAD_MEDIA, "lleva mas de 24 horas con signos digestivos"))

    if no_come:
        if especie in ("Conejo", "Exotico"):
            reglas.append((URGENCIA_ALTA, "en conejos y roedores dejar de comer es urgente"))
        elif horas is not None and horas >= 48:
            reglas.append((URGENCIA_ALTA, "lleva 2 dias o mas sin comer"))
        elif horas is not None and horas >= 24:
            reglas.append((PRIORIDAD_MEDIA, "lleva mas de 24 horas sin comer"))

    if movilidad == "cojea" and causa != "trauma":
        reglas.append((PRIORIDAD_MEDIA, "cojera"))

    if not reglas:
        return None, []
    orden = min(o for o, _ in reglas)
    # Primero los motivos que fijan el nivel final, sin repetir
    motivos = []
    for _, motivo in sorted(reglas, key=lambda r: r[0]):
        if motivo not in motivos:
            motivos.append(motivo)
    return orden, motivos


def resumen_hechos(hechos, especie):
    """Texto corto con lo que se sabe del paciente (para el prompt de Gemini y la respuesta)."""
    partes = []
    if especie:
        partes.append(f"especie: {NOMBRE_ESPECIE.get(especie, especie.lower())}")
    if hechos.get("edad") is not None:
        edad = hechos["edad"]
        partes.append(f"edad: {edad:g} anios" if edad >= 1 else f"edad: {round(edad * 12)} meses")
    elif hechos.get("joven"):
        partes.append("edad: cachorro / muy joven")
    textos = {
        "frecuencia": {"unica": "una sola vez", "varias": "varias veces", "persistente": "persistente"},
        "movilidad": {"normal": "camina con normalidad", "cojea": "cojea", "no_camina": "no puede caminar o levantarse"},
        "causa": {"trauma": "golpe o accidente", "ingesta": "pudo comer algo indebido", "enfermedad": "sin golpe ni accidente"},
    }
    for clave, etiqueta in (("frecuencia", "frecuencia"), ("movilidad", "movilidad"), ("causa", "causa")):
        if clave in hechos:
            partes.append(f"{etiqueta}: {textos[clave][hechos[clave]]}")
    if hechos.get("duracion_horas") is not None:
        horas = hechos["duracion_horas"]
        partes.append(f"duracion: {horas:g} h" if horas < 48 else f"duracion: {horas / 24:g} dias")
    return "; ".join(partes)
