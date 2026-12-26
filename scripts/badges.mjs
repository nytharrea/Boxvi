export function badge(download,value) {
 const n=Number.isSafeInteger(value)&&value>=0?value.toLocaleString('en-US'):'—'
 const label=download?'Downloads':'Views'
 const ink=download?'#052337':'#94f2d2'
 const x=download?33:30
 const len=download?64:35
 const split=x+len+8
 const digits=n==='—'?13:n.replaceAll(',','').length*7+(n.split(',').length-1)*4
 const w=split+digits+20
 const icon=download?'<path d="M12 3v12m-5-5 5 5 5-5M4 15v3q0 3 3 3h10q3 0 3-3v-3"/>':'<path d="M1.5 12Q12 -4 22.5 12Q12 28 1.5 12Z"/><circle cx="12" cy="12" r="3.2"/>'
 return `<svg xmlns="http://www.w3.org/2000/svg" role="img" aria-label="${label} ${n}" width="${w}" height="34" viewBox="0 0 ${w} 34">
<title>${label} · ${n}</title>
<defs><linearGradient id="mint" x2="1" y2=".25"><stop stop-color="#7bf6cf"/><stop offset="1" stop-color="#60dbf2"/></linearGradient></defs>
<rect x=".5" y=".5" width="${w-1}" height="33" rx="9.5" fill="${download?'url(#mint)':'#102b36'}" stroke="${download?'#54c9ca':'#28505c'}"/>
<g transform="translate(${x-21} 9) scale(.66667)" stroke="${ink}" stroke-width="2.35" stroke-linejoin="round" stroke-linecap="round" fill="none">${icon}</g>
<path d="M${split} 10v14" stroke="${ink}" stroke-opacity=".28"/>
<g font-family="Arial,Helvetica,sans-serif" font-size="12.5" font-weight="700" fill="${ink}">
<text x="${x}" y="21.4" textLength="${len}" lengthAdjust="spacingAndGlyphs">${label}</text>
<text x="${split+10+digits/2}" y="21.4" text-anchor="middle" textLength="${digits}" lengthAdjust="spacingAndGlyphs">${n}</text>
</g></svg>`
}
import {writeFileSync} from 'node:fs'
for(const [name,raw] of [['downloads',process.env.DOWNLOADS],['views',process.env.VIEWS]]){
 if(!raw) continue
 if(!/^(?:0|[1-9][0-9]*|—)$/.test(raw)) throw Error('Invalid count')
 writeFileSync('docs/images/readme/'+name+'.svg',badge(name==='downloads',Number(raw))+'\n')
}
