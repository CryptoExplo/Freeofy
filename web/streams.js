// SPDX-License-Identifier: AGPL-3.0-only
'use strict'
// The browser may not support the codec, or may expose only the audio
// stream. Read track declarations without decoding media or scanning samples.
async function containerVideo(file) {
  let page, start = 0, reads = 64, elements = 4096
  async function bytes(offset, count, limit) {
    if (offset + count > limit) throw Error('Truncated header')
    if (!page || offset < start || offset + count > start + page.length) {
      if (!reads--) throw Error('Too many reads')
      start = offset
      page = new Uint8Array(await file.slice(start, start + 16384).arrayBuffer())
    }
    return page.subarray(offset - start, offset - start + count)
  }
  function uint(data) {
    return data.reduce((value, byte) => value * 256 + byte, 0)
  }
  async function mp4(offset, end) {
    const header = await bytes(offset, 8, end)
    const id = String.fromCharCode(...header.subarray(4))
    let size = uint(header.subarray(0, 4)) || end - offset
    const extended = size === 1
    if (extended) size = uint(await bytes(offset + 8, 8, end))
    return { id, body:offset + (extended ? 16 : 8), next:offset + size }
  }
  async function ebml(offset, end) {
    // EBML IDs retain the marker bit. Sizes omit it and reserve all ones
    // for an unknown length, common on the outer Segment of a WebM file.
    const width = async pos => 1 + Math.clz32((await bytes(pos, 1, end))[0]) - 24
    const idSize = await width(offset)
    if (idSize > 4) throw Error('Bad EBML ID')
    const id = uint(await bytes(offset, idSize, end))
    const pos = offset + idSize
    const length = await width(pos)
    if (length > 8) throw Error('Bad EBML size')
    const raw = await bytes(pos, length, end)
    const mask = (1 << (8 - length)) - 1
    const body = pos + length
    const unknown = (raw[0] & mask) === mask && raw.subarray(1).every(b => b === 255)
    const size = raw.subarray(1).reduce((n,b) => n * 256 + b, raw[0] & mask)
    return { id, body, next:unknown && id === 0x18538067 ? end : body + size }
  }
  try {
    const webm = uint(await bytes(0, 4, file.size)) === 0x1a45dfa3
    const header = webm ? ebml : mp4
    async function* children(offset, end, wanted) {
      while (offset < end) {
        if (!elements--) throw Error('Too many elements')
        const { id, body, next } = await header(offset, end)
        if (next < body || next > end) throw Error('Bad element size')
        if (id === wanted) yield [body, next]
        offset = next
      }
    }
    async function first(range, id) {
      for await (const child of children(...range, id)) return child
      throw Error('Missing header')
    }
    let tracks = await first([0, file.size], webm ? 0x18538067 : 'moov')
    if (webm) tracks = await first(tracks, 0x1654ae6b)
    let audio = false
    for await (const track of children(...tracks, webm ? 0xae : 'trak')) {
      if (webm) {
        const [pos, end] = await first(track, 0x83)
        if (end - pos !== 1) return null
        const type = uint(await bytes(pos, 1, end))
        if (type === 1) return true
        if (type === 2) audio = true
      } else {
        const [pos, end] = await first(await first(track, 'mdia'), 'hdlr')
        const type = String.fromCharCode(...await bytes(pos + 8, 4, end))
        if (type === 'vide') return true
        if (type === 'soun') audio = true
      }
    }
    return audio ? false : null
  } catch { return null }
}
if (typeof module !== 'undefined') module.exports = { containerVideo }
