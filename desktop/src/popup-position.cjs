// All Electron screen bounds use device-independent pixels, including negative origins.
const POPUP_SIZE = { width: 392, height: 520 };

function placePopup(anchor, workArea, preferred = POPUP_SIZE) {
  const margin = Math.min(8, Math.floor(Math.min(workArea.width, workArea.height) / 4));
  const width = Math.max(1, Math.min(preferred.width, workArea.width - margin * 2));
  const height = Math.max(1, Math.min(preferred.height, workArea.height - margin * 2));
  const below = anchor.y + anchor.height + 8;
  const above = anchor.y - height - 8;
  let y = below + height <= workArea.y + workArea.height - margin ? below : above;
  const x = Math.max(workArea.x + margin, Math.min(anchor.x, workArea.x + workArea.width - width - margin));
  y = Math.max(workArea.y + margin, Math.min(y, workArea.y + workArea.height - height - margin));
  return { x: Math.round(x), y: Math.round(y), width: Math.round(width), height: Math.round(height) };
}

module.exports = { placePopup, POPUP_SIZE };
