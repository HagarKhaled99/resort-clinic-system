// =============================================================
//  Tables on phones (feedback Dec 2026: "fix the mobile interface, especially Android"). A wide table on a 360-px
//  screen hid most of its columns off to the side. Tables with the class "phone-cards" become one card per row on
//  small screens (CSS in App.css); this gives every cell its column name (data-label) so the card can show it.
// =============================================================
export function labelTable(table) {
  const heads = [...table.querySelectorAll('thead th')].map((th) => th.textContent.trim());
  table.querySelectorAll('tbody tr, tfoot tr').forEach((tr) => {
    let col = 0;
    [...tr.children].forEach((cell) => {
      const label = heads[col] || '';
      if (cell.getAttribute('data-label') !== label) cell.setAttribute('data-label', label);
      col += Number(cell.getAttribute('colspan')) || 1;
    });
  });
}

/** Labels the tables now and whenever React changes the page. Returns a function that stops it. */
export function watchPhoneTables(root = document.body) {
  const run = () => root.querySelectorAll('table.phone-cards').forEach(labelTable);
  run();
  if (typeof MutationObserver === 'undefined') return () => {};
  let queued = false;
  const observer = new MutationObserver(() => {
    if (queued) return;
    queued = true;
    requestAnimationFrame(() => { queued = false; run(); });
  });
  observer.observe(root, { childList: true, subtree: true, characterData: true });
  return () => observer.disconnect();
}
