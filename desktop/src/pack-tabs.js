'use strict';

window.renderPackTabs = (container, { packs, selected, panel, favorites = false, onSelect }) => {
  const choices = [
    { id: 'all', name: '모든 이모티콘', icon: '▦' },
    ...(favorites ? [{ id: 'favorites', name: '즐겨찾기', icon: '☆' }] : []),
    ...packs,
  ];
  const previousScroll = container.scrollLeft;
  const buttons = choices.map(pack => {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'pack-tab';
    button.id = `${container.id}-${pack.id}`;
    button.dataset.pack = pack.id;
    button.setAttribute('role', 'tab');
    button.setAttribute('aria-selected', String(pack.id === selected));
    button.setAttribute('aria-controls', panel.id);
    button.setAttribute('aria-label', pack.name);
    button.tabIndex = pack.id === selected ? 0 : -1;
    button.title = pack.name;
    const surface = document.createElement('span');
    surface.className = 'pack-tab-image';
    surface.setAttribute('aria-hidden', 'true');
    if (pack.coverUrl) {
      const image = document.createElement('img');
      image.src = pack.coverUrl;
      image.alt = '';
      image.draggable = false;
      surface.append(image);
    } else surface.textContent = pack.icon || '▱';
    const label = document.createElement('span');
    label.className = 'pack-tab-name';
    label.textContent = pack.name;
    button.append(surface, label);
    button.onclick = () => activate(pack.id);
    return button;
  });
  function activate(id) {
    onSelect(id);
    const tab = document.getElementById(`${container.id}-${id}`);
    tab?.focus({ preventScroll: true });
    tab?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }
  container.replaceChildren(...buttons);
  container.scrollLeft = previousScroll;
  container.setAttribute('role', 'tablist');
  container.setAttribute('aria-orientation', 'horizontal');
  panel.setAttribute('role', 'tabpanel');
  panel.setAttribute('aria-labelledby', `${container.id}-${selected}`);
  container.onkeydown = event => {
    if (event.altKey || event.ctrlKey || event.metaKey || event.isComposing) return;
    const index = choices.findIndex(pack => pack.id === event.target.dataset.pack);
    if (index < 0) return;
    let next;
    if (event.key === 'ArrowRight') next = (index + 1) % choices.length;
    if (event.key === 'ArrowLeft') next = (index + choices.length - 1) % choices.length;
    if (event.key === 'Home') next = 0;
    if (event.key === 'End') next = choices.length - 1;
    if (next === undefined) return;
    event.preventDefault();
    event.stopPropagation();
    activate(choices[next].id);
  };
};
