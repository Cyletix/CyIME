// 测试用的网页编辑器源码（LivePreviewSelectionImeTest）。page.js 由它打包，改了要重新打：
//   npm i @codemirror/view @codemirror/state @codemirror/commands esbuild && npx esbuild source.js --bundle --minify --format=iife --target=chrome80 --outfile=page.js
// 用到的库：@codemirror/view 6.44.5、@codemirror/state 6.7.6、@codemirror/commands 6.11.2，MIT 许可，见同目录 LICENSE-codemirror.txt。只在测试包里，不进安装包。
import {EditorView, keymap, Decoration, ViewPlugin} from "@codemirror/view"
import {EditorState} from "@codemirror/state"
import {defaultKeymap, history, historyKeymap} from "@codemirror/commands"
// 和 Obsidian 的实时预览一样：光标不在上面的加粗、高亮、标题，标记（** == #）不画出来，网页里也就没有这几个字。
const marks = /(\*\*|==)([^*=\n]+)\1|^#+ /gm
function hidden(view) {
  const found = [], text = view.state.doc.toString(), touch = (a, b) => view.state.selection.ranges.some(r => r.from <= b && r.to >= a)
  // 链接只画出文字，方括号和网址藏起来。
  for (const m of text.matchAll(/\[([^\]\n]+)\]\([^)\n]+\)/g)) {
    const a = m.index, b = a + m[0].length, end = a + 1 + m[1].length
    if (!touch(a, b)) found.push(Decoration.replace({}).range(a, a + 1), Decoration.replace({}).range(end, b))
  }
  for (const m of text.matchAll(marks)) {
    const a = m.index, b = a + m[0].length
    if (m[1]) {
      if (touch(a, b)) continue
      found.push(Decoration.replace({}).range(a, a + 2), Decoration.mark({class: "b"}).range(a + 2, b - 2), Decoration.replace({}).range(b - 2, b))
    } else if (!touch(a, view.state.doc.lineAt(a).to)) found.push(Decoration.replace({}).range(a, b))
  }
  return Decoration.set(found, true)
}
const live = ViewPlugin.fromClass(class {
  constructor(view) { this.decorations = hidden(view) }
  update(u) { if (u.docChanged || u.selectionSet || u.viewportChanged) this.decorations = hidden(u.view) }
}, {decorations: p => p.decorations})
window.start = (doc, preview) => {
  const view = window.view = new EditorView({parent: document.body, state: EditorState.create({doc, extensions: [
    EditorView.lineWrapping, history(), keymap.of([...defaultKeymap, ...historyKeymap]), ...(preview ? [live] : [])]})})
  window.place = at => { view.focus(); view.dispatch({selection: {anchor: at}, scrollIntoView: true}) }
  setInterval(() => { const r = view.state.selection.main
    host.state(view.state.doc.toString(), r.anchor, r.head, view.contentDOM.innerText) }, 60)
}
