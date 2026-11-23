export const previewInteractionStyleCss: string = `
  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']) {
    cursor: text;
    outline: 0;
    transition: outline-color .18s ease, box-shadow .18s ease, background-color .18s ease;
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']):not(.is-preview-hover):not(.is-preview-active):not(.is-preview-inline-editing) {
    outline: 0 !important;
    outline-offset: 0 !important;
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']):focus:not(.is-preview-hover):not(.is-preview-active):not(.is-preview-inline-editing) {
    outline: 0 !important;
    box-shadow: none !important;
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-hover,
  :where([data-template-component-root='1']):hover {
    outline: 1px solid rgba(102, 112, 133, .36);
    outline-offset: 2px;
  }

  [data-preview-source-role].is-preview-hover,
  [data-ww-source='template-asset'] :where([data-preview-source-role], [data-preview-source-index]).is-preview-hover {
    outline: 0;
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-active {
    outline: 1px solid rgba(102, 112, 133, .64);
    outline-offset: 2px;
    box-shadow: none;
    background-color: rgba(102, 112, 133, .035);
  }

  [data-preview-source-role].is-preview-active,
  [data-ww-source='template-asset'] :where([data-preview-source-role], [data-preview-source-index]).is-preview-active {
    outline: 0;
    background-color: transparent;
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-drop-before {
    box-shadow: inset 0 2px 0 rgba(102, 112, 133, .72);
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-drop-after {
    box-shadow: inset 0 -2px 0 rgba(102, 112, 133, .72);
  }

  [data-preview-movable-image="1"] {
    position: relative;
  }

  [data-preview-image-drag-handle="1"] {
    cursor: grab;
    -webkit-user-drag: element;
    user-select: none;
    touch-action: none;
  }

  [data-preview-image-drag-handle="1"]:active,
  [data-preview-movable-image="1"].is-preview-dragging [data-preview-image-drag-handle="1"] {
    cursor: grabbing;
  }

  [data-preview-movable-image="1"].is-preview-dragging {
    opacity: .64;
    outline: 2px solid rgba(22, 119, 255, .66);
    outline-offset: 10px;
  }

  [data-preview-movable-image="1"] img:not([data-preview-image-drag-handle="1"]) {
    -webkit-user-drag: none;
    user-select: none;
  }

  .pip-preview-image-resize-popover {
    position: fixed;
    z-index: 1500;
    display: inline-grid;
    grid-template-columns: auto minmax(112px, 1fr) 42px auto;
    align-items: center;
    gap: 8px;
    min-width: 264px;
    padding: 8px;
    border: 1px solid rgba(31, 45, 38, .14);
    border-radius: 12px;
    background: rgba(255, 255, 255, .98);
    box-shadow: 0 18px 40px rgba(31, 45, 38, .16);
    color: #20332b;
    font: 700 12px/1.2 -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
    backdrop-filter: blur(10px);
  }

  .pip-preview-image-resize-popover button {
    height: 28px;
    min-width: 44px;
    padding: 0 9px;
    border: 1px solid rgba(31, 45, 38, .14);
    border-radius: 8px;
    background: #fff;
    color: #20332b;
    font: inherit;
    cursor: pointer;
  }

  .pip-preview-image-resize-popover button:hover {
    border-color: rgba(7, 193, 96, .48);
    color: #058c46;
  }

  .pip-preview-image-resize-popover input[type="range"] {
    width: 100%;
    min-width: 112px;
    accent-color: #07c160;
  }

  .pip-preview-image-resize-popover output {
    min-width: 38px;
    text-align: center;
    color: #52675d;
  }

  [data-pip-image-placeholder="1"] {
    transition: border-color .18s ease, background-color .18s ease, box-shadow .18s ease, color .18s ease;
  }

  [data-pip-image-placeholder="1"]:hover {
    border-color: rgba(7, 193, 96, .56) !important;
    background-color: rgba(7, 193, 96, .07) !important;
    box-shadow: inset 0 0 0 1px rgba(7, 193, 96, .2);
    color: #058c46 !important;
  }

  @keyframes pip-inline-image-spin {
    to {
      transform: rotate(360deg);
    }
  }

  .ai-inline-image-spinner {
    display: block;
    width: 28px;
    height: 28px;
    margin: 0 auto 8px;
    border: 3px solid rgba(37, 99, 235, .18);
    border-top-color: #2563eb;
    border-radius: 999px;
    animation: pip-inline-image-spin .9s linear infinite;
    will-change: transform;
  }

  .pip-inline-image-actions {
    display: flex;
    justify-content: center;
    gap: 8px;
    margin-top: 12px;
  }

  .pip-inline-image-retry {
    min-width: 108px;
    height: 34px;
    border: 1px solid rgba(180, 35, 24, .18);
    border-radius: 10px;
    background: #fff;
    color: #b42318;
    font: inherit;
    font-size: 13px;
    font-weight: 700;
    cursor: pointer;
    padding: 0 12px;
  }

  .pip-inline-image-retry:hover {
    background: rgba(180, 35, 24, .08);
    border-color: rgba(180, 35, 24, .32);
  }

  .pip-inline-image-retry:disabled {
    cursor: wait;
    opacity: .62;
  }

  [data-preview-source-index],
  [data-preview-source-role] {
    position: relative;
  }

  [data-preview-source-index].is-preview-inline-editing,
  [data-preview-source-role].is-preview-inline-editing {
    outline: 1px solid rgba(102, 112, 133, .64);
    outline-offset: 2px;
    box-shadow: none;
    background-color: rgba(102, 112, 133, .035);
  }

  [data-ww-source='template-asset'].is-preview-hover,
  [data-template-asset-id].is-preview-hover {
    outline: 1px solid rgba(102, 112, 133, .36);
    outline-offset: 2px;
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-inline-editing.is-preview-drop-before,
  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-drop-before {
    box-shadow: inset 0 2px 0 rgba(102, 112, 133, .72);
  }

  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-inline-editing.is-preview-drop-after,
  :where([data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']).is-preview-drop-after {
    box-shadow: inset 0 -2px 0 rgba(102, 112, 133, .72);
  }

  table[data-preview-source-index] {
    table-layout: fixed;
  }

  table[data-preview-source-index] th,
  table[data-preview-source-index] td {
    box-sizing: border-box;
    height: 44px;
    min-height: 44px;
    padding: 10px 14px;
    vertical-align: middle;
  }

  table[data-preview-source-index] th :where(p, span, strong, b, em, i, u, s, a, mark, code, font) {
    color: inherit !important;
    -webkit-text-fill-color: inherit !important;
  }

  table[data-preview-source-index] th > p,
  table[data-preview-source-index] td > p {
    min-height: 24px;
    margin: 0;
    line-height: 24px;
  }

  #pip-preview-toolbar {
    position: sticky;
    top: 0;
    z-index: 999;
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
    padding: 12px 16px;
    border-bottom: 1px solid rgba(7, 193, 96, .12);
    background: rgba(249, 253, 250, .96);
    backdrop-filter: blur(10px);
    box-shadow: 0 10px 24px rgba(31, 45, 38, .06);
  }

  #pip-preview-toolbar button {
    min-width: 36px;
    height: 36px;
    border: 1px solid rgba(7, 193, 96, .14);
    border-radius: 12px;
    background: #fff;
    color: #1f2d26;
    font: inherit;
    font-weight: 600;
    cursor: pointer;
    padding: 0 10px;
  }

  #pip-preview-toolbar select,
  #pip-preview-toolbar input[type="color"] {
    height: 36px;
    border: 1px solid rgba(7, 193, 96, .14);
    border-radius: 12px;
    background: #fff;
    color: #1f2d26;
    font: inherit;
  }

  #pip-preview-toolbar select {
    padding: 0 10px;
    min-width: 96px;
  }

  #pip-preview-toolbar input[type="color"] {
    width: 40px;
    padding: 4px;
    cursor: pointer;
  }

  #pip-preview-toolbar button:hover,
  #pip-preview-toolbar select:hover,
  #pip-preview-toolbar input[type="color"]:hover {
    background: rgba(7, 193, 96, .08);
    border-color: rgba(7, 193, 96, .28);
  }

  #pip-preview-toolbar .toolbar-ai {
    min-width: 46px;
    color: #047a3d;
    background: rgba(7, 193, 96, .1);
    border-color: rgba(7, 193, 96, .22);
    font-weight: 700;
  }

  #pip-preview-toolbar .toolbar-separator {
    width: 1px;
    height: 24px;
    background: rgba(7, 193, 96, .14);
    margin: 0 2px;
  }

  #pip-preview-toolbar .toolbar-hint {
    margin-left: auto;
    color: #63776d;
    font-size: 12px;
    white-space: nowrap;
  }

  .pip-preview-context-menu {
    position: fixed;
    z-index: 1400;
    min-width: 144px;
    padding: 6px;
    border: 1px solid rgba(31, 45, 38, .14);
    border-radius: 12px;
    background: rgba(255, 255, 255, .98);
    box-shadow: 0 18px 40px rgba(31, 45, 38, .14);
    backdrop-filter: blur(10px);
  }

  .pip-preview-context-menu__button {
    display: flex;
    align-items: center;
    gap: 9px;
    width: 100%;
    min-width: 0;
    height: 36px;
    border: 0;
    border-radius: 8px;
    background: transparent;
    color: #26302c;
    text-align: left;
    font: inherit;
    font-weight: 400;
    cursor: pointer;
    padding: 0 12px;
  }

  .pip-preview-context-menu__button:hover {
    background: rgba(31, 45, 38, .06);
  }

  .pip-preview-context-menu__button:last-child {
    color: #b42318;
  }
`;

export function injectPreviewInteractionStyle(doc: Document | null | undefined): void {
  if (!doc?.head) return;
  const style = doc.getElementById("pip-preview-interaction-style") || doc.createElement("style");
  style.id = "pip-preview-interaction-style";
  style.textContent = previewInteractionStyleCss;
  if (!style.parentNode) {
    doc.head.appendChild(style);
  }
}
