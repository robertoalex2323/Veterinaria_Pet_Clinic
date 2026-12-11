/* =========================================================
   Vendedor - Registrar venta: panel de cobro
   - Botones de método de pago que controlan el <select id="metodoPago"> real
     (así registrar-venta-clientes-vendedor.js sigue mostrando el QR igual).
   - Carrito con los productos marcados en la tabla. La tabla sigue siendo la
     única fuente de verdad: quitar un ítem desmarca su casilla y
     Registrar-vendedor.js recalcula los totales.
   ========================================================= */
(() => {
  document.addEventListener('DOMContentLoaded', () => {
    const select = document.getElementById('metodoPago');
    const botones = Array.from(document.querySelectorAll('.rv-method[data-metodo]'));
    const tabla = document.getElementById('tablaProductos');
    const lista = document.getElementById('carritoLista');
    const vacio = document.getElementById('carritoVacio');

    // ---------- Método de pago ----------
    function marcarMetodo(valor) {
      botones.forEach((b) => {
        const activo = b.dataset.metodo === valor;
        b.classList.toggle('active', activo);
        b.setAttribute('aria-checked', activo ? 'true' : 'false');
        b.tabIndex = activo ? 0 : -1;
      });
    }

    function elegirMetodo(valor, enfocar) {
      if (!select || select.value === valor) {
        marcarMetodo(valor);
        return;
      }
      select.value = valor;
      select.dispatchEvent(new Event('change', { bubbles: true }));
      marcarMetodo(valor);
      if (enfocar) botones.find((b) => b.dataset.metodo === valor)?.focus();
    }

    botones.forEach((b, i) => {
      b.addEventListener('click', () => elegirMetodo(b.dataset.metodo, false));
      // Flechas para moverse dentro del grupo (patrón radiogroup)
      b.addEventListener('keydown', (e) => {
        if (!['ArrowRight', 'ArrowDown', 'ArrowLeft', 'ArrowUp'].includes(e.key)) return;
        e.preventDefault();
        const paso = (e.key === 'ArrowRight' || e.key === 'ArrowDown') ? 1 : -1;
        const siguiente = botones[(i + paso + botones.length) % botones.length];
        elegirMetodo(siguiente.dataset.metodo, true);
      });
    });
    if (select) {
      select.addEventListener('change', () => marcarMetodo(select.value));
      marcarMetodo(select.value);
    }

    // ---------- Carrito ----------
    if (!tabla || !lista) return;

    function renderCarrito() {
      const filas = Array.from(tabla.querySelectorAll('tbody tr.producto-row'));
      lista.innerHTML = '';
      let n = 0;

      filas.forEach((fila) => {
        const chk = fila.querySelector('.producto-check');
        const qty = fila.querySelector('.cantidad-input');
        if (!chk || !chk.checked || !qty) return;
        const cantidad = parseInt(qty.value, 10);
        if (!Number.isFinite(cantidad) || cantidad <= 0) return;
        n++;

        const nombre = (fila.querySelector('.producto-nombre')?.textContent || '').trim();
        const subtotal = (fila.querySelector('.row-subtotal')?.textContent || '').trim();

        const li = document.createElement('li');
        li.className = 'rv-cart-item';
        li.innerHTML =
          '<span class="rv-cart-qty"></span>' +
          '<span class="rv-cart-name"></span>' +
          '<span class="rv-cart-sub"></span>' +
          '<button type="button" class="rv-cart-remove"><i class="fas fa-xmark"></i></button>';
        li.querySelector('.rv-cart-qty').textContent = cantidad + '×';
        li.querySelector('.rv-cart-name').textContent = nombre;
        li.querySelector('.rv-cart-sub').textContent = subtotal;
        const quitar = li.querySelector('.rv-cart-remove');
        quitar.setAttribute('aria-label', 'Quitar ' + nombre);
        quitar.title = 'Quitar';
        quitar.addEventListener('click', () => {
          chk.checked = false;
          chk.dispatchEvent(new Event('change', { bubbles: true }));
        });
        lista.appendChild(li);
      });

      if (vacio) vacio.classList.toggle('d-none', n > 0);
    }

    // Registrar-vendedor.js actualiza los subtotales en estos mismos eventos;
    // se pinta en el siguiente frame para leer ya los valores nuevos.
    const programar = () => requestAnimationFrame(renderCarrito);
    ['click', 'change', 'input'].forEach((ev) => tabla.addEventListener(ev, programar));
    renderCarrito();
  });
})();
