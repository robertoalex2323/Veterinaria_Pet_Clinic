"""
Motor de recomendacion de productos para el rol Vendedor.

Combina tres senales, todas calculadas con los datos reales que envia Spring Boot
(catalogo de productos y ventas con su detalle):

  1. Contenido (TF-IDF + similitud coseno): parecido entre el perfil de la mascota
     (especie, etapa de vida, necesidad) y el nombre/categoria/descripcion de cada producto.
  2. Filtrado colaborativo item-item (similitud coseno sobre la matriz venta x producto):
     productos que suelen comprarse junto con lo que el cliente ya compro.
     Las explicaciones usan reglas de asociacion (confianza y lift de "quien compra A lleva B").
  3. Recompra / popularidad: lo que el cliente compra de forma recurrente o, si no hay cliente,
     lo mas vendido de la tienda.

Ademas suma un pequeno peso si el producto tiene una promocion vigente y excluye productos sin stock.

El modelo se ajusta en cada llamada (el catalogo y las ventas cambian a diario y son pocos datos),
por lo que no necesita un archivo .pkl ni reentrenamiento manual.
"""

import math
import random
import re
import unicodedata
from collections import Counter, defaultdict

import numpy as np
from scipy import sparse
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics.pairwise import linear_kernel

TERMINOS_ESPECIE = {
    "perro": "perro perros canino canina can dog dogs puppy cachorro",
    "gato": "gato gatos felino felina cat cats kitten gatito arena sanitaria",
    "ave": "ave aves pajaro pajaros loro periquito canario alpiste jaula semillas",
    "conejo": "conejo conejos roedor roedores heno cobayo cuy hamster pellet",
}
TERMINOS_ETAPA = {
    "cachorro": "cachorro cachorros puppy kitten junior crecimiento cria gatito",
    "adulto": "adulto adultos adult mantenimiento",
    "senior": "senior mayor geriatrico articular renal vitalidad",
}
TERMINOS_NECESIDAD = {
    "alimento": "alimento comida croqueta croquetas pienso pate lata snack premio nutricion balanceado",
    "antipulgas": "antipulgas pulgas garrapatas pipeta collar antiparasitario desparasitante simparica bravecto nexgard frontline",
    "higiene": "shampoo champu jabon limpieza toallitas higiene dental cepillo perfume peine bano",
    "articular": "articular articulaciones condroprotector glucosamina condroitina omega vitaminas suplemento",
    "accesorios": "juguete pelota correa collar arnes cama plato comedero bebedero transportador rascador",
}
# Palabras que delatan que un producto es para otra especie (para no recomendar arena a un perro)
MARCADORES_ESPECIE = {
    "perro": ("perro", "perros", "canino", "canina", "dog", "puppy"),
    "gato": ("gato", "gatos", "felino", "felina", "cat", "kitten", "gatito"),
    "ave": ("alpiste", "loro", "periquito", "canario", "pajaro"),
    "conejo": ("conejo", "roedor", "heno", "cobayo", "hamster"),
}

PESOS = {"contenido": 0.50, "colaborativo": 0.25, "recompra": 0.10, "popularidad": 0.15, "promocion": 0.10}
PESOS_FACETA = {"especie": 0.40, "necesidad": 0.40, "etapa": 0.20}
MAX_CLIENTES_EVALUACION = 200


def _normalizar(texto):
    texto = unicodedata.normalize("NFD", str(texto or ""))
    return "".join(c for c in texto if unicodedata.category(c) != "Mn").lower()


def _clave(valor):
    v = _normalizar(valor).strip()
    return "" if v in ("", "todas", "todos", "cualquiera") else v


def _tokens(texto):
    return set(re.findall(r"[a-z0-9]+", _normalizar(texto)))


def _documento(p):
    return " ".join(str(p.get(c) or "") for c in ("nombre", "categoria", "descripcion"))


# ----------------------------------------------------------------------------------------
# 1. Contenido
# ----------------------------------------------------------------------------------------

def _similitud_contenido(productos, especie, etapa, necesidad):
    """Devuelve (puntaje 0-1 por producto, detalle por faceta, conflicto de especie por producto)."""
    n = len(productos)
    facetas = {}
    if especie in TERMINOS_ESPECIE:
        facetas["especie"] = TERMINOS_ESPECIE[especie]
    if etapa in TERMINOS_ETAPA:
        facetas["etapa"] = TERMINOS_ETAPA[etapa]
    if necesidad in TERMINOS_NECESIDAD:
        facetas["necesidad"] = TERMINOS_NECESIDAD[necesidad]
    elif necesidad:
        facetas["necesidad"] = necesidad

    docs = [_normalizar(_documento(p)) for p in productos]
    conflicto = [None] * n
    if especie in MARCADORES_ESPECIE:
        for i, doc in enumerate(docs):
            toks = _tokens(doc)
            if toks & set(MARCADORES_ESPECIE[especie]):
                continue
            otra = next((e for e, marc in MARCADORES_ESPECIE.items() if e != especie and toks & set(marc)), None)
            conflicto[i] = otra

    if not facetas or n == 0:
        return None, {}, conflicto

    # n-gramas de caracteres: "canin" coincide con "canino/canina", tolera marcas y abreviaturas
    vectorizador = TfidfVectorizer(analyzer="char_wb", ngram_range=(3, 5), sublinear_tf=True)
    matriz = vectorizador.fit_transform(docs + [_normalizar(t) for t in facetas.values()])
    m_docs, m_consultas = matriz[:n], matriz[n:]
    similitudes = linear_kernel(m_consultas, m_docs)  # (facetas x productos)

    detalle = {}
    total = np.zeros(n)
    peso_total = 0.0
    for fila, nombre in enumerate(facetas):
        sim = similitudes[fila]
        maximo = sim.max()
        relativa = sim / maximo if maximo > 0 else sim  # el mejor producto de la faceta = 1
        detalle[nombre] = relativa
        total += PESOS_FACETA[nombre] * relativa
        peso_total += PESOS_FACETA[nombre]
    puntaje = total / peso_total
    for i, otra in enumerate(conflicto):
        if otra:
            puntaje[i] *= 0.3
    return puntaje, detalle, conflicto


# ----------------------------------------------------------------------------------------
# 2. Colaborativo item-item + reglas de asociacion
# ----------------------------------------------------------------------------------------

class ModeloColaborativo:
    def __init__(self, ventas):
        canastas = [set(v.get("productos") or []) for v in ventas]
        canastas = [c for c in canastas if c]
        self.n_ventas = len(canastas)
        ids = sorted({pid for c in canastas for pid in c})
        self.indice = {pid: i for i, pid in enumerate(ids)}
        if not canastas:
            self.coocurrencia = None
            return
        filas, cols = [], []
        for f, c in enumerate(canastas):
            for pid in c:
                filas.append(f)
                cols.append(self.indice[pid])
        b = sparse.csr_matrix((np.ones(len(filas)), (filas, cols)), shape=(len(canastas), len(ids)))
        self.coocurrencia = (b.T @ b).toarray()          # C[i,j] = ventas con i y j
        self.frecuencia = np.diag(self.coocurrencia).copy()
        normas = np.sqrt(np.maximum(self.frecuencia, 1e-9))
        self.similitud = self.coocurrencia / np.outer(normas, normas)
        np.fill_diagonal(self.similitud, 0.0)

    def disponible(self):
        return self.coocurrencia is not None

    def puntaje(self, pid, historial):
        """Max similitud coseno entre pid y los productos del historial, con el producto que la explica."""
        if not self.disponible() or pid not in self.indice:
            return 0.0, None
        j = self.indice[pid]
        mejor, origen = 0.0, None
        for h in historial:
            if h == pid or h not in self.indice:
                continue
            s = self.similitud[self.indice[h], j]
            if s > mejor:
                mejor, origen = s, h
        return float(mejor), origen

    def regla(self, antecedente, consecuente):
        """Confianza y lift de la regla antecedente -> consecuente."""
        i, j = self.indice[antecedente], self.indice[consecuente]
        conf = self.coocurrencia[i, j] / self.frecuencia[i] if self.frecuencia[i] else 0.0
        soporte_j = self.frecuencia[j] / self.n_ventas if self.n_ventas else 0.0
        lift = conf / soporte_j if soporte_j else 0.0
        return conf, lift

    def popularidad(self, pid):
        if not self.disponible() or pid not in self.indice:
            return 0.0
        maximo = self.frecuencia.max()
        return math.log1p(self.frecuencia[self.indice[pid]]) / math.log1p(maximo) if maximo else 0.0

    def ranking(self, historial, excluir=()):
        """Ranking de todos los productos conocidos a partir de un historial (para la evaluacion)."""
        puntajes = []
        for pid in self.indice:
            if pid in excluir:
                continue
            s, _ = self.puntaje(pid, historial)
            puntajes.append((s + 1e-6 * self.popularidad(pid), pid))
        puntajes.sort(reverse=True)
        return [pid for _, pid in puntajes]


def evaluar(ventas, k=10, semilla=7):
    """
    Evaluacion offline leave-one-out: para cada cliente con 2 o mas productos distintos se oculta
    su compra mas reciente y se mide si aparece en el top-k. Se compara con recomendar
    simplemente lo mas vendido.
    """
    por_cliente = defaultdict(list)
    for v in ventas:  # Spring las envia en orden cronologico
        if v.get("cliente_id") is not None:
            for pid in v.get("productos") or []:
                por_cliente[v["cliente_id"]].append(pid)

    rng = random.Random(semilla)
    aciertos_cf = aciertos_pop = evaluados = 0
    for cliente, compras in list(por_cliente.items())[:MAX_CLIENTES_EVALUACION]:
        distintos = list(dict.fromkeys(compras))
        if len(distintos) < 2:
            continue
        oculto = distintos[-1]          # el ultimo producto nuevo que compro
        historial = set(distintos[:-1])
        # Reentrena sin ese producto en las ventas del cliente para no filtrar la respuesta
        ventas_sin = []
        for v in ventas:
            prods = list(v.get("productos") or [])
            if v.get("cliente_id") == cliente:
                prods = [p for p in prods if p != oculto]
            ventas_sin.append({"cliente_id": v.get("cliente_id"), "productos": prods})
        modelo = ModeloColaborativo(ventas_sin)
        if not modelo.disponible():
            continue
        evaluados += 1
        if oculto in modelo.ranking(historial, excluir=historial)[:k]:
            aciertos_cf += 1
        populares = sorted((p for p in modelo.indice if p not in historial),
                           key=lambda p: (-modelo.frecuencia[modelo.indice[p]], rng.random()))
        if oculto in populares[:k]:
            aciertos_pop += 1

    if evaluados < 5:
        return {"clientes_evaluados": evaluados, "k": k,
                "nota": "Se necesitan al menos 5 clientes con 2 o mas productos comprados para evaluar."}
    return {
        "clientes_evaluados": evaluados,
        "k": k,
        "hit_rate_colaborativo": round(aciertos_cf / evaluados, 4),
        "hit_rate_popularidad": round(aciertos_pop / evaluados, 4),
    }


# ----------------------------------------------------------------------------------------
# API
# ----------------------------------------------------------------------------------------

def recomendar(payload):
    productos = [p for p in (payload.get("productos") or []) if p.get("id") is not None]
    ventas = payload.get("ventas") or []
    cliente_id = payload.get("cliente_id")
    especie = _clave(payload.get("especie"))
    etapa = _clave(payload.get("etapa"))
    necesidad = _clave(payload.get("necesidad"))
    top_n = int(payload.get("top_n") or 12)

    # Sin stock no se puede vender: no se recomienda
    productos = [p for p in productos if (p.get("stock") or 0) > 0]
    nombres = {p["id"]: p.get("nombre") or f"Producto {p['id']}" for p in payload.get("productos") or []}

    colaborativo = ModeloColaborativo(ventas)
    historial = Counter()
    if cliente_id is not None:
        for v in ventas:
            if v.get("cliente_id") == cliente_id:
                historial.update(v.get("productos") or [])
    hay_historial = bool(historial) and colaborativo.disponible()

    contenido, detalle_facetas, conflicto = _similitud_contenido(productos, especie, etapa, necesidad)

    componentes_activos = {"promocion"}
    if contenido is not None:
        componentes_activos.add("contenido")
    if hay_historial:
        componentes_activos.update({"colaborativo", "recompra"})
    elif colaborativo.disponible():
        componentes_activos.add("popularidad")
    peso_total = sum(PESOS[c] for c in componentes_activos)
    max_recompra = max(historial.values()) if historial else 1

    items = []
    for i, p in enumerate(productos):
        pid = p["id"]
        comp = {"contenido": 0.0, "colaborativo": 0.0, "recompra": 0.0, "popularidad": 0.0, "promocion": 0.0}
        factores = []

        if contenido is not None:
            comp["contenido"] = float(contenido[i])
            etiquetas = {"especie": "especie", "etapa": "etapa de vida", "necesidad": "necesidad"}
            coincide = [etiquetas[f] for f, v in detalle_facetas.items() if v[i] >= 0.5]
            if coincide:
                factores.append(f"Contenido (TF-IDF): coincide en {', '.join(coincide)} "
                                f"({int(round(comp['contenido'] * 100))}% de similitud con el perfil).")
            if conflicto[i]:
                factores.append(f"Penalizado: el producto parece orientado a {conflicto[i]}.")

        if hay_historial:
            s, origen = colaborativo.puntaje(pid, historial)
            comp["colaborativo"] = s
            if origen is not None and s > 0:
                conf, lift = colaborativo.regla(origen, pid)
                factores.append(f"Quienes compran «{nombres.get(origen, origen)}» (ya comprado por el cliente) "
                                f"tambien llevan este producto: confianza {conf:.0%}, lift {lift:.1f}.")
            if historial.get(pid):
                comp["recompra"] = historial[pid] / max_recompra
                veces = historial[pid]
                factores.append(f"El cliente ya lo compro {veces} {'vez' if veces == 1 else 'veces'} (posible recompra).")
        elif colaborativo.disponible():
            comp["popularidad"] = colaborativo.popularidad(pid)
            if comp["popularidad"] > 0:
                ventas_p = int(colaborativo.frecuencia[colaborativo.indice[pid]])
                factores.append(f"Popularidad: aparece en {ventas_p} {'venta' if ventas_p == 1 else 'ventas'} registradas.")

        if p.get("promo"):
            comp["promocion"] = 1.0
            factores.append(f"Promocion vigente: {p['promo'].get('texto') or p['promo'].get('tipo')}.")

        stock = p.get("stock") or 0
        if stock <= 5:
            factores.append(f"Stock bajo: quedan {stock} unidades.")

        puntaje = sum(PESOS[c] * comp[c] for c in componentes_activos) / peso_total if peso_total else 0.0
        items.append({
            "id": pid,
            "afinidad": int(round(puntaje * 100)),
            "puntaje": round(puntaje, 4),
            "componentes": {c: round(comp[c], 3) for c in componentes_activos},
            "factores": factores,
        })

    items.sort(key=lambda it: it["puntaje"], reverse=True)
    items = items[:top_n]

    partes = []
    if "contenido" in componentes_activos:
        partes.append("similitud de contenido TF-IDF con el perfil de la mascota")
    if hay_historial:
        partes.append(f"filtrado colaborativo item-item sobre {colaborativo.n_ventas} ventas "
                      f"y el historial del cliente ({sum(historial.values())} productos comprados)")
    elif colaborativo.disponible():
        partes.append(f"popularidad en {colaborativo.n_ventas} ventas registradas")
    if cliente_id is not None and not historial:
        partes.append("el cliente aun no tiene compras registradas")

    return {
        "items": items,
        "mensaje": "Ranking calculado con " + "; ".join(partes) + "." if partes else "Ranking por promociones vigentes.",
        "modelo": {
            "algoritmo": "Contenido TF-IDF + Filtrado colaborativo item-item + Reglas de asociacion",
            "componentes": sorted(componentes_activos),
            "pesos": {c: PESOS[c] for c in sorted(componentes_activos)},
            "ventas_analizadas": colaborativo.n_ventas,
            "productos_evaluados": len(productos),
            "historial_cliente": sum(historial.values()),
        },
        "metricas": evaluar(ventas) if payload.get("evaluar", True) else None,
    }
