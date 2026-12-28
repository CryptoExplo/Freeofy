// SPDX-License-Identifier: AGPL-3.0-only
const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const vm = require('node:vm')
const script = fs.readFileSync(require.resolve('../music.js'), 'utf8')

function session(total, library = []) {
  const sent = [], collections = new Map()
  const context = vm.createContext({
    paired:true, listing:false, active:null, navigator:{}, library, collections,
    resetTimeout() {}, go() {}, write(value) { sent.push(value) },
    $() { return null },
    stopLink(reason) { vm.runInContext('endMusic(' + JSON.stringify(reason) + ')', context) },
    dbWork:async (_, action) => action(null, null, { put() {} })
  })
  const receive = vm.runInContext(script + '\nmusicSupported = true; syncMusic(); receiveMusic', context)
  receive({ kind:'music', source:'a'.repeat(64), total })
  return { receive, sent, collections }
}
const song = number => ({ number, trackKey:number.toString(16).padStart(64,'0'), bytes:300 })
const ready = { kind:'musicReady' }

test('a complete, already saved library refreshes lists without fetching files', async () => {
  const items = Array.from({ length:50000 }, (_, i) => song(i * 2))
  const local = items.map(t => ({ id:'desktop:' + t.trackKey + '/' + t.bytes }))
  const { receive, sent, collections } = session(items.length, local)
  for (let i = 0; i < items.length; i += 32) receive({ kind:'songs', items:items.slice(i,i+32) })
  receive({ kind:'playlist', name:'Ends', ids:[49999,0,49999], more:false })
  receive(ready)
  await new Promise(resolve => setImmediate(resolve))
  assert.deepEqual(sent.map(m => m.kind), ['music'])
  const snapshot = collections.get('a'.repeat(64))
  assert.equal(snapshot.songs.length,50000)
  assert.equal(snapshot.songs[49999],local.at(-1).id)
  assert.deepEqual(snapshot.playlists[0].ids,[49999,0,49999])
})

test('incomplete or out-of-range music lists never replace the stored copy', () => {
  const { receive, sent, collections } = session(1)
  assert.throws(() => receive(ready))
  receive({ kind:'songs', items:[song(4)] })
  assert.throws(() => receive({ kind:'album', name:'Bad', ids:[1], more:false }))
  receive({ kind:'playlist', name:'Continued', ids:[0], more:true })
  assert.throws(() => receive({ kind:'album', name:'Continued', ids:[0], more:false }))
  assert.throws(() => receive(ready))
  assert.equal(collections.size,0)
  assert.equal(sent.length,1)
})
