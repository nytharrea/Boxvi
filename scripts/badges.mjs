import {readFileSync,writeFileSync} from 'node:fs'
import {execFileSync} from 'node:child_process'
const dir='docs/images/readme/'
const repo='nytharrea/Boxvi'
const home='https://github.com/'+repo
const api=path=>JSON.parse(execFileSync('gh',['api','repos/'+repo+'/'+path],{encoding:'utf8',maxBuffer:16*1024*1024}))
const release=api('releases/latest')
const tag=release.tag_name
if(!/^v\d+\.\d+\.\d+$/.test(tag)) throw Error('Unexpected release tag')
const apps=['Mobile','TV'].map(type=>{
  const asset=release.assets.find(a=>a.name==='Boxvi-'+tag+'-'+type+'.apk')
  if(!asset || !(asset.size>0)) throw Error('Missing '+type)
  return asset
})
function attested(asset){
  if(!/^sha256:[0-9a-f]{64}$/.test(asset.digest)) return false
  try {
    return api('attestations/'+asset.digest).attestations.some(({bundle})=>{
      const s=JSON.parse(Buffer.from(bundle.dsseEnvelope.payload,'base64'))
      const w=s.predicate?.buildDefinition?.externalParameters?.workflow
      return s.predicateType==='https://slsa.dev/provenance/v1' &&
        w?.repository===home && w.path==='.github/workflows/release.yml' &&
        w.ref==='refs/tags/'+tag && s.subject.some(x=>'sha256:'+x.digest.sha256===asset.digest)
    })
  } catch { console.warn('::warning::Could not read APK provenance'); return false }
}
const ok=apps.every(attested)
const paths={
 mobile:'M8 2h8q2 0 2 2v16q0 2-2 2H8q-2 0-2-2V4q0-2 2-2zm3 17h2',
 tv:'M4 4h16q2 0 2 2v9q0 2-2 2H4q-2 0-2-2V6q0-2 2-2zm4 17h8m-4-4v4',
 latest:'M3 3h9l10 10-9 9L3 12ZM8 8h.2',
 provenance:'M12 2 3 6v5q0 7 9 11 9-4 9-11V6Z'+(ok?'m-4 10 3 3 5-6':''),
 downloads:'M12 3v12m-5-5 5 5 5-5M4 15v3q0 3 3 3h10q3 0 3-3v-3',
 views:'M1.5 12Q12 -4 22.5 12Q12 28 1.5 12ZM15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0'
}
function draw(id,label,n='') {
 const download=['mobile','latest','downloads'].includes(id)
 const len={mobile:49,tv:65,latest:37,provenance:ok?51:80,downloads:64,views:35}[id]
 const digits=[...n].reduce((a,c)=>a+('.,'.includes(c)?4:8),0)
 const icon='<path d="'+paths[id]+'"/>'
 const ink=download?'#052337':'#94f2d2'
 const x=download?33:30
 const split=x+len+8
 const w=n?split+digits+20:x+len+11
 writeFileSync(dir+id+'.svg', `<svg xmlns="http://www.w3.org/2000/svg" role="img" aria-label="${label} ${n}" width="${w}" height="34" viewBox="0 0 ${w} 34">
<title>${label} · ${n}</title>
<defs><linearGradient id="mint" x2="1" y2=".25"><stop stop-color="#7bf6cf"/><stop offset="1" stop-color="#60dbf2"/></linearGradient></defs>
<rect x=".5" y=".5" width="${w-1}" height="33" rx="9.5" fill="${download?'url(#mint)':'#102b36'}" stroke="${download?'#54c9ca':'#28505c'}"/>
<g transform="translate(${x-21} 9) scale(.66667)" stroke="${ink}" stroke-width="2.35" stroke-linejoin="round" stroke-linecap="round" fill="none">${icon}</g>
${n?`<path d="M${split} 10v14" stroke="${ink}" stroke-opacity=".28"/>`:''}
<g font-family="Arial,Helvetica,sans-serif" font-size="12.5" font-weight="700" fill="${ink}">
<text x="${x}" y="21.4" textLength="${len}" lengthAdjust="spacingAndGlyphs">${label}</text>
${n?`<text x="${split+10+digits/2}" y="21.4" text-anchor="middle" textLength="${digits}" lengthAdjust="spacingAndGlyphs">${n}</text>`:''}
</g></svg>\n`)
}
function count(raw){
 if(!/^\d+$/.test(raw))throw Error('Invalid count')
 const n=Number(raw)
 return new Intl.NumberFormat('en-US',{notation:n>=10000?'compact':'standard',maximumFractionDigits:1}).format(n)
}
const size=a=>'APK  ↓  '+(a.size/1e6).toFixed(1)+' MB'
draw('mobile','Android')
draw('tv','Android TV')
draw('latest','Latest',tag)
draw('provenance',ok?'Attested':'Unconfirmed')
draw('downloads','Downloads',count(process.env.DOWNLOADS))
if(process.env.VIEWS)draw('views','Views',count(process.env.VIEWS))
const links=[...apps.map(a=>home+'/releases/download/'+tag+'/'+a.name),home+'/releases/latest',home+'/attestations',home+'/releases',null]
const images=Object.keys(paths).map((id,i)=>{
 const img='<img src="'+dir+id+'.svg" height="34" title="'+(i<2?size(apps[i]):i===5?'Repository views over 14 days':id)+'" alt="'+['Download Android APK','Download TV APK',tag,ok?'Attested':'Unconfirmed','Release asset downloads','Repository views over 14 days'][i]+'">'
 return links[i]?'<a href="'+links[i]+'">'+img+'</a>':img
})
const block='<p align="center">\n  '+[0,2,4].map(i=>images.slice(i,i+2).join(' ')).join('<br>\n  ')+'\n</p>'
const md=readFileSync('README.md','utf8')
const re=/<!-- badges -->[\s\S]*?<!-- end badges -->/
if(!re.test(md))throw Error('Missing badge markers')
writeFileSync('README.md',md.replace(re,'<!-- badges -->\n'+block+'\n<!-- end badges -->'))
