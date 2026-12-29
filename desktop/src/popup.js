'use strict';
const api = window.quick;
const $ = selector => document.querySelector(selector);
let data = { packs: [], stickers: [] };
let copying = false;
let revision = 0;
let selectedPack = 'all';
function usageHint() {
  return data.automaticPaste ? '입력란에서 단축키로 열기 → PNG·JPG 클릭으로 붙여넣기 · GIF·WebP는 끌어놓기'
    : 'PNG·JPG는 클릭해 복사 후 Ctrl+V · GIF·WebP는 끌어놓기';
}

function message(text) { $('#quick-message').textContent = text; }
function packName(id) { return data.packs.find(pack => pack.id === id)?.name || ''; }

async function run(action) {
  try { await action(); }
  catch (error) { message(error.message || '작업을 완료하지 못했어요.'); }
}

function render() {
  const query = $('#quick-search').value.trim().normalize('NFKC').toLocaleLowerCase('ko');
  const favorites = $('#quick-favorites').getAttribute('aria-pressed') === 'true';
  window.renderPackTabs($('#quick-pack-tabs'), { packs: data.packs, selected: selectedPack, panel: $('#quick-list'),
    onSelect: id => { selectedPack = id; render(); } });
  $('#quick-pack-name').textContent = selectedPack === 'all' ? '모든 이모티콘' : packName(selectedPack);
  const shown = data.stickers.filter(item => (!favorites || item.favorite) && (selectedPack === 'all' || item.packId === selectedPack)
    && `${item.name} ${item.sourceName} ${packName(item.packId)}`.normalize('NFKC').toLocaleLowerCase('ko').includes(query))
    .sort((a, b) => b.createdAt - a.createdAt || a.name.localeCompare(b.name, 'ko'));
  $('#quick-count').textContent = `${shown.length}개`;
  $('#quick-list').replaceChildren();
  if (!shown.length) {
    const empty = document.createElement('div');
    empty.className = 'empty';
    const title = document.createElement('strong');
    title.textContent = data.stickers.length ? '조건에 맞는 이모티콘이 없어요' : '첫 이모티콘을 담아 보세요';
    empty.append(title, data.stickers.length ? '검색어나 묶음, 즐겨찾기 조건을 바꿔 보세요.' : '보관함을 열어 이미지나 GIF를 등록하세요.');
    $('#quick-list').append(empty);
  }
  for (const item of shown) {
    const originalOnly = ['image/gif', 'image/webp'].includes(item.mime);
    const button = document.createElement('button');
    button.className = 'quick-sticker';
    button.dataset.id = item.id;
    button.setAttribute('aria-label', `${item.name} ${originalOnly ? '원본 끌어놓기' : data.automaticPaste ? '입력창에 붙여넣기' : '이미지 복사'}`);
    button.title = `${item.name} · ${packName(item.packId)}\n${originalOnly ? '채팅창으로 끌어 놓으세요.' : data.automaticPaste
      ? '클릭하면 팝업을 열기 전 입력창에 붙여넣습니다. 첨부 내용을 확인한 뒤 직접 전송하세요.' : '클릭해 복사하거나 채팅창으로 끌어 놓으세요.'}`;
    button.draggable = true;
    button.ondragstart = event => { event.preventDefault(); api.drag(item.id); };
    button.ondragend = () => api.dragEnd();
    button.onclick = () => {
      if (originalOnly) { message('GIF·WebP는 채팅창으로 끌어 놓으세요. 원본 저장은 보관함에서 할 수 있어요.'); return; }
      if (copying) return;
      copying = true;
      button.disabled = true;
      const selectedRevision = revision;
      run(async () => {
        try {
          const result = await api.use(item.id);
          if (selectedRevision === revision) message(result.message);
        }
        finally { copying = false; button.disabled = false; }
      });
    };
    const image = document.createElement('img');
    image.src = item.url; image.alt = ''; image.draggable = false; image.loading = 'lazy';
    const name = document.createElement('span'); name.textContent = item.name;
    const format = document.createElement('small'); format.textContent = item.mime.split('/')[1].toUpperCase();
    button.append(image, name, format);
    $('#quick-list').append(button);
  }
}

async function refresh() {
  const current = ++revision;
  $('#quick-list').setAttribute('aria-busy', 'true');
  try {
    const snapshot = await api.list();
    if (current !== revision) return;
    data = snapshot;
    if (!data.packs.some(pack => pack.id === selectedPack)) selectedPack = 'all';
    $('#quick-position').textContent = snapshot.positionSource === 'caret' ? '입력 커서 근처' : '마우스 포인터 근처';
    render();
    message(usageHint());
    $('#quick-search').focus();
    $('#quick-search').select();
  } finally { if (current === revision) $('#quick-list').setAttribute('aria-busy', 'false'); }
}

$('#quick-search').oninput = render;
$('#quick-favorites').onclick = () => {
  $('#quick-favorites').setAttribute('aria-pressed', String($('#quick-favorites').getAttribute('aria-pressed') !== 'true'));
  render();
};
$('#quick-close').onclick = () => run(() => api.hide());
$('#quick-library').onclick = () => run(() => api.library());
document.addEventListener('keydown', event => {
  if (event.isComposing) return;
  if (event.key === 'Escape') { event.preventDefault(); run(() => api.hide()); }
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'f') { event.preventDefault(); $('#quick-search').focus(); }
  const buttons = [...document.querySelectorAll('.quick-sticker')];
  const index = buttons.indexOf(document.activeElement);
  if (event.key === 'ArrowDown' && document.activeElement === $('#quick-search') && buttons.length) {
    event.preventDefault(); buttons[0].focus();
  } else if (index >= 0 && ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(event.key)) {
    const offset = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -4, ArrowDown: 4 }[event.key];
    event.preventDefault(); buttons[Math.max(0, Math.min(buttons.length - 1, index + offset))].focus();
  }
});
api.onOpened(() => run(refresh));
api.onError(message);
