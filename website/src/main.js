import QRCode from 'qrcode'

const captions = {
  chat: 'Hẹn cả hội đi chơi trong một cuộc trò chuyện chung.',
  photo: 'Gửi ngay tấm ảnh vừa chụp vào cuộc trò chuyện.',
  call: 'Gọi video để cùng ngắm biển từ hai nơi khác nhau.'
}
const choices = document.querySelectorAll('[data-story]')
for (const button of choices) {
  button.onclick = () => {
    for (const item of choices) item.setAttribute('aria-pressed', item === button)
    const selected = button.dataset.story
    for (const panel of document.querySelectorAll('[data-preview]')) {
      panel.hidden = panel.dataset.preview !== selected
    }
    document.querySelector('#caption').textContent = captions[selected]
  }
}

const water = document.querySelector('.sparkles')
for (let i = 0; i < 15; i++) {
  const star = document.createElementNS('http://www.w3.org/2000/svg','svg')
  star.innerHTML = '<use href="#shine"/>'
  star.style.left = (i * 37 % 97) + '%'
  star.style.top = (i * 23 % 86) + '%'
  star.style.fontSize = (8 + i % 6) + 'px'
  star.style.animationDelay = -(i * .23) + 's'
  water.append(star)
}

// Gently modulated filtered noise, generated locally only after explicit playback.
const sound = document.querySelector('.sound')
let sea
function createSurf() {
  const ctx = new AudioContext()
  const noise = ctx.createBuffer(2,ctx.sampleRate * 6,ctx.sampleRate)
  for (let channel = 0; channel < 2; channel++) {
    const samples = noise.getChannelData(channel)
    for (let i=0;i<samples.length;i++) samples[i] = Math.random()*2-1
  }
  const water = ctx.createBufferSource()
  water.buffer = noise
  water.loop = true
  const filter = ctx.createBiquadFilter()
  filter.type = 'lowpass'
  filter.frequency.value = 720
  const volume = ctx.createGain()
  volume.gain.value = .105
  const swell = ctx.createOscillator()
  const depth = ctx.createGain()
  depth.gain.value = .076
  swell.frequency.value = .145
  swell.connect(depth).connect(volume.gain)
  water.connect(filter).connect(volume).connect(ctx.destination)
  swell.start()
  water.start()
  return ctx
}
if (!window.AudioContext) sound.hidden = true
sound.onclick = async () => {
  const play = sound.getAttribute('aria-pressed') === 'false'
  sea ??= createSurf()
  if (play) await sea.resume()
  else await sea.suspend()
  sound.setAttribute('aria-pressed',play)
  sound.title = play ? 'Tắt tiếng sóng biển' : 'Bật tiếng sóng biển'
  sound.setAttribute('aria-label',sound.title)
}

const menu = document.querySelector('.menu')
const nav = document.querySelector('nav')
function toggleMenu(open) {
  nav.classList.toggle('open', open)
  menu.setAttribute('aria-expanded', open)
  menu.setAttribute('aria-label', open ? 'Đóng trình đơn' : 'Mở trình đơn')
}
menu.onclick = () => toggleMenu(!nav.classList.contains('open'))
document.addEventListener('click', e => {
  if (!menu.contains(e.target)) toggleMenu(false)
})
document.addEventListener('keydown', e => {
  if (e.key === 'Escape' && nav.classList.contains('open')) {
    toggleMenu(false)
    menu.focus()
  }
})

const dialog = document.querySelector('dialog')
const canvas = dialog.querySelector('canvas')
const link = document.querySelector('#address')
const feedback = document.querySelector('#feedback')
const help = document.querySelector('#qr-help')
const copy = document.querySelector('#copy')
const local = ['localhost','127.0.0.1','[::1]'].includes(location.hostname)
const url = new URL('./', location.href)
const lan = document.querySelector('meta[name="preview-lan"]')?.content
if (local && lan) url.hostname = lan
document.querySelector('#scan').onclick = async () => {
  feedback.textContent = ''
  dialog.showModal()
  if (url.protocol === 'file:' || (local && !lan)) {
    canvas.hidden = copy.hidden = link.hidden = true
    help.textContent = 'Mở trang qua địa chỉ mạng Wi-Fi của máy tính hoặc tên miền để tạo mã QR dùng được trên điện thoại.'
    return
  }
  if (lan) help.textContent = 'Kết nối điện thoại với cùng mạng Wi-Fi rồi quét mã để mở trang tải.'
  link.textContent = link.href = url.href
  try {
    await QRCode.toCanvas(canvas, url.href, {scale:32, margin:4, color:{dark:'#102345'}})
    // The encoder writes inline pixel dimensions. Let CSS fit the actual viewport instead.
    canvas.style.removeProperty('width')
    canvas.style.removeProperty('height')
  } catch {
    canvas.hidden = true
    feedback.textContent = 'Hãy sao chép liên kết bên trên.'
  }
}
copy.onclick = async () => {
  try {
    await navigator.clipboard.writeText(url.href)
    feedback.textContent = 'Đã sao chép liên kết.'
  } catch {
    const range = document.createRange()
    range.selectNodeContents(link)
    const selection = getSelection()
    selection.removeAllRanges()
    selection.addRange(range)
    feedback.textContent = document.execCommand('copy') ? 'Đã sao chép liên kết.' : 'Nhấn giữ liên kết để sao chép.'
  }
}
