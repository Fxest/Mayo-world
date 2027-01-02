package world.mayo.browser.adblock

/** One CSS rule per selector, so a selector the engine rejects only loses itself. */
fun hideCss(selectors: List<String>) = selectors.filter { '{' !in it && '}' !in it && ":has-text" !in it }
    .joinToString("") { "$it{display:none!important}" }

/** Highlights the tapped element and reports a selector for it. Nothing is hidden until confirmed. */
const val PICKER_JS = """(()=>{
if(window.__mayoPick)return;
const esc=s=>CSS.escape(s);
const selector=e=>{const path=[];for(;e&&e!==document.body&&path.length<4;e=e.parentElement){
 if(e.id&&!/\d{4,}/.test(e.id)){path.unshift('#'+esc(e.id));break}
 let s=e.localName+[...e.classList].filter(c=>!/\d{4,}/.test(c)).slice(0,3).map(c=>'.'+esc(c)).join('');
 const same=e.parentElement?[...e.parentElement.children].filter(x=>x.localName===e.localName):[];
 if(same.length>1)s+=':nth-of-type('+(same.indexOf(e)+1)+')';
 path.unshift(s)}return path.join(' > ')};
const tap=ev=>{ev.preventDefault();ev.stopImmediatePropagation();const e=ev.target;
 if(!e||e===document.body||e===document.documentElement)return;
 window.__mayoPick.clear();window.__mayoPick.el=e;e.style.outline='3px solid #E53935';
 const s=selector(e);window.mayoPick&&window.mayoPick.postMessage(s)};
window.__mayoPick={el:null,
 clear(){if(this.el)this.el.style.outline=''},
 hide(){if(this.el)this.el.style.setProperty('display','none','important');this.stop()},
 stop(){this.clear();document.removeEventListener('click',tap,true);delete window.__mayoPick}};
document.addEventListener('click',tap,true)})()"""
