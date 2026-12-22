'use strict';
const api = window.pocket;
const $ = selector => document.querySelector(selector);
let data = { packs: [], stickers: [] };
let view = 'all';
let selectedId = null;
let busy = false;
let naming = null;
let toastTimer;

function element(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}

function toast(message) {
  clearTimeout(toastTimer);
  // Native modal dialogs sit above ordinary z-index layers.
  const host = [...document.querySelectorAll('dialog[open]')].at(-1) || document.body;
  host.append($('#toast'));
  $('#toast').textContent = message;
  $('#toast').hidden = false;
  toastTimer = setTimeout(() => { $('#toast').hidden = true; }, 5000);
}

async function run(action) {
  if (busy) return;
  busy = true;
  $('#content').setAttribute('aria-busy', 'true');
  document.querySelectorAll('button').forEach(button => { button.disabled = true; });
  try { await action(); }
  catch (error) { toast(error.message || '작업을 완료하지 못했어요.'); }
  finally {
    busy = false;
    $('#content').setAttribute('aria-busy', 'false');
    document.querySelectorAll('button').forEach(button => { button.disabled = false; });
    updateDetail();
  }
}

function packName(id) { return data.packs.find(pack => pack.id === id)?.name || '내 이모티콘'; }
function targetPack() { return ['all', 'favorites'].includes(view) ? 'default' : view; }
function matches(item, query) {
  return `${item.name} ${item.sourceName} ${packName(item.packId)}`.normalize('NFKC').toLocaleLowerCase('ko').includes(query);
}

async function refresh() {
  data = await api.list();
  render();
  updateDetail();
}

function navButton(id, label, icon, count) {
  const button = element('button', `nav-button${view === id ? ' active' : ''}`);
  button.setAttribute('aria-current', view === id ? 'page' : 'false');
  button.append(element('span', 'nav-icon', icon), element('span', 'nav-name', label), element('span', 'nav-count', String(count)));
  button.onclick = () => { view = id; render(); };
  return button;
}

function render() {
  $('#navigation').replaceChildren(
    navButton('all', '모든 이모티콘', '▦', data.stickers.length),
    navButton('favorites', '즐겨찾기', '☆', data.stickers.filter(item => item.favorite).length),
  );
  $('#packs').replaceChildren(...data.packs.map(pack => navButton(pack.id, pack.name, '▱', data.stickers.filter(item => item.packId === pack.id).length)));
  $('#heading').textContent = view === 'all' ? '모든 이모티콘' : view === 'favorites' ? '즐겨찾기' : packName(view);
  $('#rename-pack').hidden = ['all', 'favorites'].includes(view);
  const inView = data.stickers.filter(item => view === 'all' || (view === 'favorites' ? item.favorite : item.packId === view));
  $('#total').textContent = String(inView.length);
  const query = $('#search').value.trim().normalize('NFKC').toLocaleLowerCase('ko');
  const shown = inView.filter(item => matches(item, query)).sort((a, b) => $('#sort').value === 'name'
    ? a.name.localeCompare(b.name, 'ko') : b.createdAt - a.createdAt || a.name.localeCompare(b.name, 'ko'));
  $('#result-count').textContent = query ? `검색 결과 ${shown.length}개` : `이모티콘 ${shown.length}개`;
  const content = $('#content');
  content.replaceChildren();
  if (!shown.length) {
    const empty = element('div', 'empty');
    empty.append(element('div', 'empty-icon', query ? '⌕' : view === 'favorites' ? '☆' : '▱'));
    empty.append(element('h2', '', query ? '검색 결과가 없어요' : view === 'favorites' ? '좋아하는 이모티콘을 모아 보세요' : '첫 이모티콘을 담아 볼까요?'));
    empty.append(element('p', '', query ? '다른 이름이나 묶음 이름으로 검색해 보세요.' : view === 'favorites'
      ? '이모티콘의 별을 누르면 이곳에서 빠르게 찾을 수 있어요.' : '이미지가 담긴 폴더를 끌어 놓거나, 아래 버튼으로 등록해 보세요.'));
    if (!query && view !== 'favorites') {
      const button = element('button', 'button primary', '＋ 이모티콘 등록하기');
      button.onclick = importFiles;
      empty.append(button, element('small', '', '등록한 이미지는 이 PC에만 저장됩니다.'));
    }
    content.append(empty);
    return;
  }
  const grid = element('div', 'sticker-grid');
  for (const item of shown) {
    const card = element('article', 'sticker-card');
    card.dataset.id = item.id;
    const open = element('button', 'sticker-open');
    open.setAttribute('aria-label', `${item.name} 미리보기`);
    open.draggable = true;
    open.ondragstart = event => { event.preventDefault(); api.drag(item.id); };
    open.onclick = () => { selectedId = item.id; updateDetail(); $('#detail-dialog').showModal(); };
    const surface = element('div', 'sticker-image');
    const image = element('img');
    image.src = item.url;
    image.alt = item.name;
    image.loading = 'lazy';
    image.draggable = false;
    surface.append(image);
    const info = element('div', 'card-info');
    info.append(element('span', 'card-name', item.name), element('span', 'card-pack', packName(item.packId)));
    open.append(surface, info);
    const favorite = element('button', 'card-favorite', item.favorite ? '★' : '☆');
    favorite.setAttribute('aria-label', `${item.name} 즐겨찾기`);
    favorite.setAttribute('aria-pressed', String(item.favorite));
    favorite.onclick = () => run(async () => { await api.favorite(item.id); await refresh(); });
    card.append(open, favorite, element('span', 'format-tag', item.mime.split('/')[1].toUpperCase()));
    grid.append(card);
  }
  content.append(grid);
}

function updateDetail() {
  const item = data.stickers.find(sticker => sticker.id === selectedId);
  if (!item) { if ($('#detail-dialog').open) $('#detail-dialog').close(); return; }
  $('#detail-title').textContent = item.name;
  $('#detail-image').src = item.url;
  $('#detail-image').alt = item.name;
  $('#detail-meta').textContent = `${packName(item.packId)} · ${item.width} × ${item.height} · ${(item.bytes / 1024).toFixed(1)} KB · ${item.sourceName}`;
  $('#detail-favorite').textContent = item.favorite ? '★' : '☆';
  $('#detail-favorite').setAttribute('aria-pressed', String(item.favorite));
  const originalOnly = ['image/gif', 'image/webp'].includes(item.mime);
  $('#detail-copy').hidden = originalOnly;
  $('#detail-tip').textContent = originalOnly
    ? '위 이미지를 채팅창에 끌어 놓으세요. GIF·WebP는 원본 파일로 첨부해야 움직임이 유지됩니다.'
    : '이미지를 채팅창에 끌어 놓거나 복사한 뒤 Ctrl+V로 붙여넣으세요. 첨부 지원은 메신저마다 다를 수 있어요.';
}

async function showImport(result) {
  if (!result) return;
  if (result.packId) view = result.packId;
  $('#search').value = '';
  await refresh();
  const summary = `${result.added}개 등록 · ${result.skipped}개 중복 건너뜀 · ${result.failed.length}개 실패`;
  if (result.failed.length || result.skipped || result.added === 0) {
    $('#report-summary').textContent = result.added === 0 && result.skipped === 0 && !result.failed.length
      ? '등록할 이미지가 없어요. 선택한 폴더 바로 안의 PNG, GIF, WebP, JPG만 가져옵니다.' : summary;
    $('#report-errors').replaceChildren(...result.failed.map(item => element('li', '', `${item.name}: ${item.reason}`)));
    $('#report-dialog').showModal();
  } else toast(`${result.added}개의 이모티콘을 담았어요.`);
}

function importFiles() { return run(async () => showImport(await api.importFiles(targetPack()))); }
$('#import-files').onclick = importFiles;
$('#import-folder').onclick = () => run(async () => showImport(await api.importFolder()));
$('#search').oninput = render;
$('#sort').onchange = render;
$('#pin').onclick = () => run(async () => {
  const pinned = await api.pin($('#pin').getAttribute('aria-pressed') !== 'true');
  $('#pin').setAttribute('aria-pressed', String(pinned));
});

function openName(heading, value, save) {
  naming = save;
  $('#name-heading').textContent = heading;
  $('#name-input').value = value;
  $('#name-dialog').showModal();
  $('#name-input').focus();
  $('#name-input').select();
}
$('#new-pack').onclick = () => openName('새 묶음 만들기', '', async name => { view = await api.createPack(name); });
$('#rename-pack').onclick = () => openName('묶음 이름 변경', packName(view), name => api.renamePack(view, name));
$('#name-cancel').onclick = () => $('#name-dialog').close();
$('#name-form').onsubmit = event => {
  event.preventDefault();
  const name = $('#name-input').value.trim();
  if (!name) { $('#name-input').focus(); return; }
  run(async () => { await naming(name); $('#name-dialog').close(); await refresh(); });
};
$('.close-detail').onclick = () => $('#detail-dialog').close();
$('#detail-image').ondragstart = event => { event.preventDefault(); api.drag(selectedId); };
$('#detail-favorite').onclick = () => run(async () => { await api.favorite(selectedId); await refresh(); });
function copySelected() {
  return run(async () => { await api.copy(selectedId); toast('이미지를 복사했어요. 채팅창에서 Ctrl+V로 붙여넣으세요.'); });
}
$('#detail-copy').onclick = copySelected;
$('#detail-export').onclick = () => run(async () => { if (await api.export(selectedId)) toast('원본 이미지를 저장했어요.'); });
$('#detail-rename').onclick = () => openName('이모티콘 이름 변경', data.stickers.find(item => item.id === selectedId).name, name => api.renameSticker(selectedId, name));
$('#detail-delete').onclick = () => run(async () => { if (await api.deleteSticker(selectedId)) { await refresh(); toast('보관함에서 삭제했어요.'); } });
$('#report-close').onclick = () => $('#report-dialog').close();
document.querySelectorAll('dialog').forEach(dialog => dialog.addEventListener('click', event => {
  if (event.target !== dialog || busy) return;
  const rect = dialog.getBoundingClientRect();
  if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) dialog.close();
}));
document.addEventListener('keydown', event => {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'f') {
    if (document.querySelector('dialog[open]')) return;
    event.preventDefault(); $('#search').focus();
  }
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'c'
    && $('#detail-dialog').open && !$('#name-dialog').open && !window.getSelection().toString()) {
    event.preventDefault(); copySelected();
  }
});
let dragDepth = 0;
document.addEventListener('dragenter', event => {
  if (!Array.from(event.dataTransfer.types).includes('Files')) return;
  event.preventDefault();
  dragDepth++;
  if (!busy && !document.querySelector('dialog[open]')) $('#drop-overlay').hidden = false;
});
document.addEventListener('dragover', event => { event.preventDefault(); });
document.addEventListener('dragleave', () => { if (--dragDepth <= 0) { dragDepth = 0; $('#drop-overlay').hidden = true; } });
document.addEventListener('drop', event => {
  event.preventDefault(); dragDepth = 0; $('#drop-overlay').hidden = true;
  if (busy || document.querySelector('dialog[open]')) return;
  const files = Array.from(event.dataTransfer.files);
  if (files.length) run(async () => showImport(await api.importDrop(files, targetPack())));
});
api.onDragError(toast);
run(refresh);
