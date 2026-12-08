const status = document.querySelector('#heap-clock-status');
const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');
let request;

function replaceHeap(next) {
    const current = document.querySelector('#heap-view');
    const previous = new Map();
    const scrollLeft = current.querySelector('.tree-scroll')?.scrollLeft ?? 0;
    if (!reducedMotion.matches) {
        for (const node of current.querySelectorAll('[data-batch-id]')) {
            previous.set(node.dataset.batchId, {node, bounds: node.getBoundingClientRect()});
        }
    }
    current.replaceWith(next);
    const scroller = next.querySelector('.tree-scroll');
    if (scroller) scroller.scrollLeft = scrollLeft;
    if (reducedMotion.matches) return;

    const timing = {duration: 220, easing: 'ease-out'};
    for (const node of next.querySelectorAll('[data-batch-id]')) {
        const old = previous.get(node.dataset.batchId);
        previous.delete(node.dataset.batchId);
        if (old) {
            const bounds = node.getBoundingClientRect();
            const x = old.bounds.left - bounds.left;
            const y = old.bounds.top - bounds.top;
            node.animate([
                {transform: `translate(calc(-50% + ${x}px), calc(-50% + ${y}px))`},
                {transform: 'translate(-50%, -50%)'}
            ], timing);
        } else {
            node.animate([{opacity: 0}, {opacity: 1}], timing);
        }
    }
    for (const {node, bounds} of previous.values()) {
        const ghost = node.cloneNode(true);
        ghost.removeAttribute('data-batch-id');
        ghost.setAttribute('aria-hidden', 'true');
        Object.assign(ghost.style, {
            position: 'fixed', transform: 'none', pointerEvents: 'none',
            left: `${bounds.left}px`, top: `${bounds.top}px`, width: `${bounds.width}px`
        });
        document.body.append(ghost);
        const fade = ghost.animate([{opacity: 1}, {opacity: 0}], timing);
        fade.finished.then(() => ghost.remove(), () => ghost.remove());
    }
}

async function loadHeap(url, controlId) {
    request?.abort();
    const controller = new AbortController();
    request = controller;
    const current = document.querySelector('#heap-view');
    current.setAttribute('aria-busy', 'true');
    try {
        const response = await fetch(url, {signal: controller.signal, cache: 'no-store'});
        if (!response.ok) throw new Error('Unable to load heap');
        const html = new DOMParser().parseFromString(await response.text(), 'text/html');
        const next = html.querySelector('#heap-view');
        const dateHeader = html.querySelector('#effective-date');
        if (!next || !dateHeader) throw new Error('Missing heap view');
        if (controller.signal.aborted) return;

        const restoreFocus = document.activeElement?.id === controlId;
        replaceHeap(next);
        if (restoreFocus) document.getElementById(controlId)?.focus({preventScroll: true});
        document.querySelector('#effective-date').replaceWith(dateHeader);
        if (response.url !== location.href) history.replaceState(null, '', response.url);
        const date = next.querySelector('#demo-date').textContent;
        const summary = next.querySelector('.empty') ?? next.querySelector('#heap-node-count');
        status.textContent = `Demo date: ${date} · ${summary.textContent}`;
    } catch {
        if (controller.signal.aborted) return;
        location.assign(url);
    } finally {
        if (request === controller) current.removeAttribute('aria-busy');
    }
}

document.addEventListener('click', event => {
    const control = event.target.closest('[data-clock-control]');
    if (!control || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    loadHeap(new URL(control.href), control.id);
});
window.addEventListener('pageshow', event => {
    if (event.persisted) location.reload();
});
