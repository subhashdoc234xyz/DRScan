import { useEffect, useMemo, useRef, useState } from 'react'
import { AnimatePresence, motion, useMotionValue, useSpring } from 'framer-motion'
import { Activity, ArrowDownRight, ArrowLeft, ArrowRight, BadgeCheck, BarChart3, Camera, Check, ChevronDown, CircleHelp, Clock3, Delete, Download, Eye, FileImage, FileText, HeartPulse, History, ImagePlus, LayoutDashboard, LoaderCircle, LockKeyhole, Menu, Moon, MoveRight, ScanEye, Search, Settings, ShieldCheck, Sparkles, Sun, Upload, Wifi, X } from 'lucide-react'
import { jsPDF } from 'jspdf'
import retinaEye from './assets/retina-eye.png'

const API = window.drscanDesktop?.apiBaseUrl || 'http://127.0.0.1:8000'
const DISCLAIMER = 'DRScan is a screening support tool and does not replace diagnosis by a qualified eye specialist.'
const GRADE = [
  { name: 'No DR', tone: 'grade-0', note: 'No visible signs detected' },
  { name: 'Mild', tone: 'grade-1', note: 'Mild signs detected' },
  { name: 'Moderate', tone: 'grade-2', note: 'Referable signs detected' },
  { name: 'Severe', tone: 'grade-3', note: 'Urgent specialist review advised' },
  { name: 'Proliferative', tone: 'grade-4', note: 'Urgent specialist review advised' },
]

function RetinaLens() {
  return <div className="retina-scene" aria-hidden="true">
    <div className="lens-glow" />
    <div className="scan-ring ring-one" /><div className="scan-ring ring-two" /><div className="scan-ring ring-three" />
    <motion.img className="retina-reference" src={retinaEye} alt="" animate={{ scale: [1, 1.024, 1], rotate: [-.5, .5, -.5] }} transition={{ duration: 7, repeat: Infinity, ease: 'easeInOut' }} />
    <div className="scan-line" />
    <span className="retina-target"><i /></span>
    <span className="retina-tag"><span className="tag-dot" />AI RETINAL SCAN ACTIVE</span>
    <i className="particle particle-a"/><i className="particle particle-b"/><i className="particle particle-c"/><i className="particle particle-d"/>
  </div>
}

function CountUp({ value, suffix = '' }) {
  const [count, setCount] = useState(0)
  useEffect(() => {
    let start = 0
    const end = Number(value)
    const timer = setInterval(() => {
      start += Math.max(1, end / 32)
      if (start >= end) { setCount(end); clearInterval(timer) } else setCount(Math.floor(start))
    }, 30)
    return () => clearInterval(timer)
  }, [value])
  return <>{count}{suffix}</>
}

function Reveal({ children, delay = 0, className = '' }) {
  return <motion.div className={className} initial={{ opacity: 0, y: 24 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true, amount: .14 }} transition={{ duration: .65, delay, ease: [.22, 1, .36, 1] }}>{children}</motion.div>
}

function Brand({ light = false }) { return <div className={`brand ${light ? 'brand-light' : ''}`}><span className="brand-mark"><Eye size={17} strokeWidth={2.6}/></span><span>DR<span>Scan</span></span></div> }

function Landing({ onStart }) {
  const x = useMotionValue(0)
  const y = useMotionValue(0)
  const sx = useSpring(x, { stiffness: 70, damping: 18 })
  const sy = useSpring(y, { stiffness: 70, damping: 18 })
  function parallax(event) {
    const rect = event.currentTarget.getBoundingClientRect()
    x.set((event.clientX - rect.left - rect.width / 2) / 34)
    y.set((event.clientY - rect.top - rect.height / 2) / 34)
  }
  return <main className="landing">
    <header className="site-header">
      <a href="#top" className="brand-link"><Brand /></a>
      <nav><a href="#features">Features</a><a href="#workflow">How it works</a><a href="#clinical">Clinical details</a><a href="#about">About</a></nav>
      <button className="button button-emerald header-cta" onClick={onStart}>Try a Demo Scan <ArrowRight size={15}/></button>
    </header>
    <section className="hero" id="top" onMouseMove={parallax} onMouseLeave={() => { x.set(0); y.set(0) }}>
      <div className="hero-grid" />
      <motion.div className="hero-copy" initial={{ opacity: 0, x: -28 }} animate={{ opacity: 1, x: 0 }} transition={{ duration: .75 }}>
        <div className="eyebrow dark-eyebrow"><span className="status-dot"/> EXPLAINABLE AI FOR EYE HEALTH</div>
        <h1>See diabetic retinopathy<br/><em>before it steals sight.</em></h1>
        <p>DRScan screens retinal images in seconds and demonstrates exactly why—empowering community health workers and rural clinics to screen early, refer confidently, and help protect vision for life.</p>
        <div className="hero-actions"><button className="button button-emerald" onClick={onStart}><ScanEye size={17}/> Try a Demo Scan <ArrowRight size={15}/></button><a className="button button-glass" href="#workflow">How it works <MoveRight size={15}/></a></div>
        <div className="hero-stats"><div><strong><CountUp value={92} suffix=".0%"/></strong><span>MODEL ACCURACY</span></div><div><strong><ArrowDownRight size={18}/> &lt; 2s</strong><span>SCREENING TIME</span></div><div><strong><CountUp value={5}/></strong><span>SEVERITY GRADES</span></div></div>
      </motion.div>
      <motion.div className="hero-art" style={{ x: sx, y: sy }} initial={{ opacity: 0, scale: .9 }} animate={{ opacity: 1, scale: 1 }} transition={{ duration: 1, delay: .1 }}><RetinaLens /></motion.div>
      <a className="scroll-cue" href="#about"><span>EXPLORE CLINICAL PLATFORM</span><ChevronDown size={15}/></a>
    </section>
    <section className="intro-section section-pad" id="about">
      <Reveal className="section-heading"><span className="eyebrow light-eyebrow"><HeartPulse size={13}/> PUBLIC HEALTH CHALLENGE</span><h2>Diabetic retinopathy is the leading cause<br/>of preventable working-age blindness.</h2><p>Asymptomatic in early stages, retinal microvascular lesions often go unnoticed.<br/>By the time patients notice vision loss, irreversible damage may have occurred.</p></Reveal>
      <div className="stat-cards"><Reveal delay={.04}><article className="stat-card"><span className="icon-tile mint"><Activity/></span><small>GLOBAL IMPACT</small><strong>77M+</strong><p>Indians living with diabetes. Millions need regular retinal screening to protect sight.</p><span className="card-foot"><BadgeCheck size={13}/> Public health estimate</span></article></Reveal><Reveal delay={.12}><article className="stat-card"><span className="icon-tile coral"><Clock3/></span><small>ACCESS GAP</small><strong>1 : 100k</strong><p>Specialist to population ratio in many underserved areas, delaying access to care.</p><span className="card-foot coral-text"><ArrowDownRight size={13}/> Specialist access is limited</span></article></Reveal><Reveal delay={.2}><article className="stat-card"><span className="icon-tile mint"><ShieldCheck/></span><small>PREVENTABLE</small><strong>87%</strong><p>Vision loss preventable through early detection and timely intervention.</p><span className="card-foot"><BadgeCheck size={13}/> WHO prevention target</span></article></Reveal></div>
    </section>
    <section className="workflow-section section-pad" id="workflow">
      <Reveal className="section-heading"><span className="eyebrow light-eyebrow"><Sparkles size={13}/> FOUR-STEP CARE PATHWAY</span><h2>From fundus capture to actionable triage<br/>in four intuitive steps.</h2><p>Optimized for healthcare workers, ophthalmic technicians, and field nurses.</p></Reveal>
      <div className="workflow-grid">{[['01','Upload fundus image','Attach a standard retinal photograph for secure screening.'],['02','Automated quality gate','Check focus and brightness before inference.'],['03','AI grades severity (0–4)','Review the model’s severity estimate and confidence.'],['04','Heatmap & referral report','See the focus map and recommendation for follow-up.']].map(([n,title,desc],i)=><Reveal key={n} delay={i*.06}><article className="step-card"><span className="step-num">{n}</span><div className="step-icon">{[<Upload/>,<BadgeCheck/>,<Activity/>,<FileText/>][i]}</div><h3>{title}</h3><p>{desc}</p><span className="step-meta"><Check size={12}/> Secure · Private · Traceable</span></article></Reveal>)}</div>
    </section>
    <section className="regions-section section-pad" id="features">
      <Reveal className="region-copy"><span className="eyebrow light-eyebrow">SEE THE SIGNAL</span><h2>See the retinal regions<br/>driving every decision.</h2><p>Conventional deep learning leaves clinicians guessing. DRScan surfaces Grad-CAM visualizations that show where the model focused so teams can review the finding with context.</p><ul><li><span className="region-dot red"/><span><b>Microaneurysms &amp; hemorrhages</b><small>Small early lesions highlighted for closer review.</small></span></li><li><span className="region-dot amber"/><span><b>Hard exudates &amp; deposits</b><small>Bright retinal changes shown in the heatmap.</small></span></li><li><span className="region-dot green"/><span><b>Optic disc &amp; macula orientation</b><small>Understand image focus and clinical context.</small></span></li></ul><button className="button button-outline" onClick={onStart}>Explore the workflow <ArrowRight size={15}/></button></Reveal>
      <Reveal delay={.14} className="compare-card"><div className="compare-top"><span><span className="status-dot"/> LIVE EXPLAINABILITY PREVIEW</span><span>GRAD-CAM</span></div><div className="retina-compare"><RetinaLens/><div className="compare-overlay"/><span className="compare-label">MODEL ATTENTION</span></div><div className="compare-caption"><span>Original fundus view</span><span><i/> AI focus regions</span></div></Reveal>
    </section>
    <section className="feature-section section-pad" id="clinical"><Reveal className="section-heading"><span className="eyebrow light-eyebrow">BUILT FOR FIELD SCREENING</span><h2>Engineered for rigorous screening.</h2><p>Built for care teams and clinics running retinal screening across communities.</p></Reveal><div className="feature-grid">{[['AI severity grading','Five-level ICDR classification to support triage decisions.'],['Grad-CAM visual explanations','Visual focus map helps teams review what influenced the model.'],['Instant image quality check','Flag blurry or low-light images before screening.'],['Plain-language reports','Clear explanations and practical next steps.'],['Secure scan history','Patient records stay on your local device.'],['Offline-first workflow','Local inference on the laptop without sending images to a cloud service.']].map(([title,desc],i)=><Reveal delay={(i%3)*.05} key={title}><article className="feature-card"><span className="icon-tile mint">{[<BarChart3/>,<Eye/>,<ScanEye/>,<FileText/>,<LockKeyhole/>,<Wifi/>][i]}</span><h3>{title}</h3><p>{desc}</p></article></Reveal>)}</div></section>
    <section className="grades-section section-pad"><Reveal className="section-heading"><span className="eyebrow light-eyebrow">INTERNATIONAL ICDR SEVERITY CONTINUUM</span><h2>Five grades. A clearer path to care.</h2><p>Every scan maps to one of five standardized diabetic retinopathy levels.</p></Reveal><div className="grade-strip">{GRADE.map((g,i)=><Reveal delay={i*.04} key={g.name}><article className={`grade-card ${g.tone}`}><span>GRADE {i}</span><h3>{g.name}</h3><p>{g.note}</p><small>{i<2?'Routine follow-up':'Specialist review advised'}</small></article></Reveal>)}</div></section>
    <section className="validation-section section-pad"><Reveal className="section-heading"><span className="eyebrow mint-eyebrow">MODEL VALIDATION</span><h2>Designed for a measured workflow.</h2><p>DRScan provides a model estimate with visual context for clinician review.</p></Reveal><div className="validation-cards"><article><strong>5</strong><span>grading classes</span><small>ICDR severity continuum</small></article><article><strong>384×384</strong><span>image input</span><small>Standardized retinal preprocessing</small></article><article><strong>Local</strong><span>on-device inference</span><small>Runs on your DRScan laptop</small></article></div><div className="disclaimer-inline"><CircleHelp size={15}/><span><b>Screening support only.</b> Model estimates can be wrong. Refer to a qualified specialist for diagnosis and care.</span></div></section>
    <footer className="site-footer"><Brand light/><div><b>DRScan</b><p>Explainable AI screening support for retinal health.</p></div><span>© DRScan · Clinical support technology</span></footer>
  </main>
}

function SeverityBadge({ grade }) {
  const item = GRADE[grade] || GRADE[0]
  return <div className={`severity-badge ${item.tone}`}><span>GRADE {grade}</span><strong>{item.name}</strong></div>
}

function StatCard({ icon: Icon, label, value, tone = '' }) { return <article className="dash-stat"><span className={`dash-icon ${tone}`}><Icon size={18}/></span><div><small>{label}</small><strong>{value}</strong></div></article> }

function ResultView({ result, imageUrl, patient, onNewScan }) {
  const [split, setSplit] = useState(52)
  const heatmap = `data:image/png;base64,${result.grad_cam_png_base64}`
  function downloadReport() {
    const pdf = new jsPDF()
    pdf.setFillColor(4, 35, 26); pdf.rect(0, 0, 210, 43, 'F')
    pdf.setTextColor(255,255,255); pdf.setFontSize(23); pdf.text('DRScan Screening Report', 16, 22)
    pdf.setFontSize(10); pdf.text('AI-assisted retinal screening support', 16, 31)
    pdf.setTextColor(31,41,55); pdf.setFontSize(12); pdf.text(`Patient: ${patient.patient_name || 'Not provided'}`, 16, 58)
    pdf.text(`Patient ID: ${patient.patient_id || 'Not provided'}    Age: ${patient.age || 'Not provided'}`, 16, 68)
    pdf.text(`Date: ${new Date().toLocaleString()}`, 16, 78)
    pdf.setFontSize(17); pdf.text(`Grade ${result.grade}: ${result.grade_name}`, 16, 97)
    pdf.setFontSize(12); pdf.text(`Confidence: ${result.confidence_percent}%`, 16, 108)
    pdf.text(`Referable: ${result.referable ? 'Yes' : 'No'}`, 16, 118)
    pdf.setFontSize(10); const explanation = pdf.splitTextToSize(`Explanation: ${result.explanation}`, 178); pdf.text(explanation, 16, 132)
    const recommendation = pdf.splitTextToSize(`Recommendation: ${result.recommendation}`, 178); pdf.text(recommendation, 16, 151)
    pdf.setTextColor(108,117,125); pdf.setFontSize(9); pdf.text(DISCLAIMER, 16, 278, { maxWidth: 178 })
    pdf.save(`DRScan-report-${result.scan_id}.pdf`)
  }
  return <div className="result-layout">
    <div className="result-main card-surface">
      <div className="panel-heading"><div><span className="eyebrow light-eyebrow">SCREENING RESULT</span><h2>Retinal analysis</h2></div><button className="button button-outline small-button" onClick={onNewScan}><ScanEye size={15}/> New scan</button></div>
      <div className="result-summary"><SeverityBadge grade={result.grade}/><div className="confidence-block"><small>MODEL CONFIDENCE</small><strong>{result.confidence_percent}%</strong><div className="confidence-track"><i style={{ width: `${result.confidence_percent}%` }}/></div></div><span className={`referable-pill ${result.referable?'is-referable':''}`}>{result.referable?'SPECIALIST REVIEW':'ROUTINE FOLLOW-UP'}</span></div>
      {result.grade===0?<div className="comparison-wrap no-dr-image"><div className="comparison-labels"><span>Original fundus image</span></div><div className="comparison-image"><img src={imageUrl} alt="Original fundus image"/></div></div>:<div className="comparison-wrap"><div className="comparison-labels"><span>Original image</span><span>Grad-CAM heatmap</span></div><div className="comparison-image"><img src={imageUrl} alt="Uploaded fundus"/><img className="comparison-top" style={{ clipPath: `inset(0 0 0 ${split}%)` }} src={heatmap} alt="Grad-CAM overlay"/><div className="compare-divider" style={{ left: `${split}%` }}><span><ArrowLeft size={12}/><ArrowRight size={12}/></span></div><input aria-label="Drag to compare original and heatmap" type="range" min="5" max="95" value={split} onChange={(e)=>setSplit(Number(e.target.value))}/></div><div className="compare-hint">Drag the slider to compare the original image and model focus map</div></div>}
      <div className="quality-row"><span className="quality-icon"><Check size={15}/></span><div><b>Image quality: {result.image_quality.status}</b><small>{result.image_quality.reason}</small></div></div>
      <div className="probability-panel"><div className="subheading"><h3>Grade probabilities</h3><span>MODEL OUTPUT</span></div>{Object.entries(result.probabilities).map(([grade,prob])=><div className="prob-row" key={grade}><span>Grade {grade} · {GRADE[grade].name}</span><div className="prob-track"><i className={`prob-fill ${GRADE[grade].tone}`} style={{width:`${Number(prob)*100}%`}}/></div><b>{(Number(prob)*100).toFixed(1)}%</b></div>)}</div>
    </div>
    <aside className="result-aside"><article className="insight-card"><span className="icon-tile mint"><Sparkles/></span><span className="eyebrow light-eyebrow">PLAIN-LANGUAGE EXPLANATION</span><p>{result.explanation}</p></article><article className="recommendation-card"><div className="recommendation-title"><span className="icon-tile coral"><HeartPulse/></span><div><small>RECOMMENDED NEXT STEP</small><strong>{result.referable?'Specialist assessment':'Continue routine screening'}</strong></div></div><p>{result.recommendation}</p></article><button className="button button-emerald report-button" onClick={downloadReport}><Download size={16}/> Download PDF Report</button><div className="disclaimer-box"><ShieldCheck size={16}/><p>{DISCLAIMER}</p></div></aside>
  </div>
}

function HistoryDetail({ scan, onBack }) {
  const [showHeatmap, setShowHeatmap] = useState(false)
  const original = scan.original_image_data_url
  const heatmap = scan.grade > 0 && scan.grad_cam_png_base64 ? `data:image/png;base64,${scan.grad_cam_png_base64}` : ''
  const image = showHeatmap && heatmap ? heatmap : original || heatmap
  const names = ['No DR', 'Mild', 'Moderate', 'Severe', 'Proliferative']
  return <motion.section key="history-detail" className="page-content" initial={{opacity:0,y:12}} animate={{opacity:1,y:0}} exit={{opacity:0,y:-8}}>
    <div className="page-title result-title"><div><span className="eyebrow light-eyebrow">SAVED SCREENING · SCAN #{scan.id}</span><h1>Scan details</h1><p>{scan.date ? new Date(scan.date).toLocaleString() : 'Date unavailable'}</p></div><button className="button button-outline" onClick={onBack}><ArrowLeft size={15}/> Back to history</button></div>
    <div className="history-detail-grid">
      <section className="card-surface history-detail-result"><div className="history-detail-grade"><SeverityBadge grade={scan.grade}/><div><small>MODEL CONFIDENCE</small><strong>{scan.confidence_percent}%</strong><span className={`referable-pill ${scan.referable?'is-referable':''}`}>{scan.referable?'Referable':'Routine'}</span></div></div>
        <h2>Fundus image and AI focus map</h2>
        {image ? <img className="history-detail-image" src={image} alt={showHeatmap ? 'Saved AI focus heatmap' : 'Saved original fundus image'} /> : <div className="history-image-missing">This older scan does not have a saved image. New scans will keep the original image in local history.</div>}
        {original && heatmap && <div className="history-image-toggle"><button className={!showHeatmap?'selected':''} onClick={()=>setShowHeatmap(false)}>Original image</button><button className={showHeatmap?'selected':''} onClick={()=>setShowHeatmap(true)}>AI focus heatmap</button></div>}
        <div className="history-detail-block"><h3>Plain-language explanation</h3><p>{scan.explanation}</p></div>
        <div className="history-detail-block"><h3>Recommended next step</h3><p>{scan.recommendation}</p></div>
        <div className="history-detail-block"><h3>Image quality: {scan.image_quality?.status || 'Unknown'}</h3><p>{scan.image_quality?.reason || 'No image-quality information was saved.'}</p></div>
      </section>
      <aside className="history-detail-side card-surface"><h2>Patient details</h2><dl><dt>Patient name</dt><dd>{scan.patient_name || 'Not provided'}</dd><dt>Patient ID</dt><dd>{scan.patient_id || 'Not provided'}</dd><dt>Age</dt><dd>{scan.age != null ? `${scan.age} years` : 'Not provided'}</dd><dt>Predicted grade</dt><dd>Grade {scan.grade}: {scan.grade_name || names[scan.grade] || 'Unknown'}</dd><dt>Referral</dt><dd>{scan.referable ? 'Specialist review advised' : 'Routine follow-up'}</dd></dl><h2>Class probabilities</h2><div className="history-probabilities">{names.map((name,grade)=><div key={grade}><span>Grade {grade} · {name}</span><b>{((Number(scan.probabilities?.[String(grade)]) || 0)*100).toFixed(1)}%</b></div>)}</div><p className="history-disclaimer">{DISCLAIMER}</p></aside>
    </div>
  </motion.section>
}

function App() {
  const [inApp, setInApp] = useState(false)
  const [view, setView] = useState('dashboard')
  const [theme, setTheme] = useState(() => localStorage.getItem('drscan-theme') || 'system')
  const [apiStatus, setApiStatus] = useState('checking')
  const [history, setHistory] = useState([])
  const [historyDetail, setHistoryDetail] = useState(null)
  const [historyError, setHistoryError] = useState('')
  const [historyLoading, setHistoryLoading] = useState(false)
  const [clearingHistory, setClearingHistory] = useState(false)
  const [search, setSearch] = useState('')
  const [file, setFile] = useState(null)
  const [imageUrl, setImageUrl] = useState('')
  const [patient, setPatient] = useState({ patient_id: '', patient_name: '', age: '' })
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const fileRef = useRef(null)

  useEffect(() => {
    const resolved = theme === 'system' ? (window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light') : theme
    document.documentElement.dataset.theme = resolved
    localStorage.setItem('drscan-theme', theme)
  }, [theme])

  useEffect(() => {
    if (theme !== 'system') return
    const preference = window.matchMedia('(prefers-color-scheme: dark)')
    const update = () => { document.documentElement.dataset.theme = preference.matches ? 'dark' : 'light' }
    preference.addEventListener('change', update)
    return () => preference.removeEventListener('change', update)
  }, [theme])

  async function loadHealth() {
    try { const r = await fetch(`${API}/health`); if (!r.ok) throw new Error(); await r.json(); setApiStatus('CPU mode') }
    catch { setApiStatus('Backend unavailable') }
  }
  async function loadHistory() {
    try { const r = await fetch(`${API}/history?limit=100`); if (r.ok) setHistory((await r.json()).items || []) }
    catch { /* status surfaced in the header and settings view */ }
  }
  async function clearHistory() {
    if (!window.confirm('Clear all saved scans and images from this device? This cannot be undone.')) return
    setClearingHistory(true); setHistoryError('')
    try {
      const response = await fetch(`${API}/history`, { method: 'DELETE' })
      if (!response.ok) throw new Error('Could not clear scan history. Please try again.')
      setHistory([]); setHistoryDetail(null); setSearch('')
    } catch (e) { setHistoryError(e.message || 'Could not clear scan history.') }
    finally { setClearingHistory(false) }
  }
  async function openHistoryItem(id) {
    setHistoryLoading(true); setHistoryError(''); setHistoryDetail(null); setView('history-detail')
    try {
      const response = await fetch(`${API}/history/${id}`)
      if (!response.ok) throw new Error('Could not load this saved scan. Refresh history and try again.')
      setHistoryDetail(await response.json())
    } catch (e) {
      setHistoryError(e.message || 'Could not load this saved scan.')
      setView('history')
    } finally { setHistoryLoading(false) }
  }
  useEffect(() => { loadHealth(); loadHistory(); const timer = setInterval(loadHealth, 15000); return () => clearInterval(timer) }, [])
  useEffect(() => { if (!file) { setImageUrl(''); return } const url = URL.createObjectURL(file); setImageUrl(url); return () => URL.revokeObjectURL(url) }, [file])

  async function submitScan(event) {
    event.preventDefault(); setError('')
    if (!file) { setError('Choose a retinal image before running the scan.'); return }
    setBusy(true); setView('analyzing')
    const form = new FormData(); form.append('image', file); form.append('patient_id', patient.patient_id); form.append('patient_name', patient.patient_name)
    if (patient.age) form.append('age', patient.age)
    try {
      const response = await fetch(`${API}/predict`, { method: 'POST', body: form })
      if (!response.ok) { const body = await response.json().catch(()=>({})); throw new Error(body.detail || 'The scan could not be completed.') }
      setResult(await response.json()); await loadHistory(); setView('result')
    } catch (e) { setError(e.message === 'Failed to fetch' ? 'The local DRScan service is not responding. Close and reopen the desktop app, or start the backend from the project venv.' : e.message); setView('new-scan') }
    finally { setBusy(false) }
  }
  function removeSelectedImage() { setFile(null); if (fileRef.current) fileRef.current.value=''; setError('') }
  function resetScan() { removeSelectedImage(); setPatient({patient_id:'',patient_name:'',age:''}); setResult(null); setHistoryDetail(null); setHistoryError(''); setError(''); setView('new-scan') }
  const filteredHistory = useMemo(() => history.filter((item) => `${item.patient_id || ''} ${item.patient_name || ''} ${item.grade_name || ''}`.toLowerCase().includes(search.toLowerCase())), [history, search])
  const navItems = [['dashboard','Dashboard',LayoutDashboard],['new-scan','New Scan',ScanEye],['history','History',History],['settings','Settings',Settings]]
  if (!inApp) return <Landing onStart={() => { setInApp(true); setView('dashboard') }} />
  return <div className="app-shell">
    <aside className="sidebar"><div className="sidebar-brand"><Brand/><span className="app-label">SCREENING PLATFORM</span></div><div className="sidebar-group-label">WORKSPACE</div><nav className="side-nav">{navItems.map(([id,label,Icon])=><button key={id} className={(view===id||(id==='history'&&view==='history-detail'))?'active':''} onClick={()=>{if(id==='new-scan')resetScan();else{setView(id);setError('');if(id==='history')loadHistory()}}}><Icon size={17}/><span>{label}</span>{id==='history'&&history.length>0&&<i>{history.length}</i>}</button>)}</nav><div className="sidebar-bottom"><div className="backend-card"><span className={`status-dot ${apiStatus==='Backend unavailable'?'offline':''}`}/><div><small>LOCAL AI ENGINE</small><b>{apiStatus}</b></div></div><button className="back-home" onClick={()=>setInApp(false)}><ArrowLeft size={15}/> Back to overview</button><div className="sidebar-user"><span className="user-avatar">DR</span><div><b>DRScan Workspace</b><small>Local screening environment</small></div></div></div></aside>
    <main className="app-main"><header className="app-topbar"><div><span className="breadcrumb">Workspace</span><span className="crumb-slash">/</span><b>{view==='new-scan'?'New Scan':view==='result'?'Scan Result':view==='analyzing'?'Analyzing':view==='history'?'History':view==='history-detail'?'Scan Details':view==='settings'?'Settings':'Dashboard'}</b></div><div className="topbar-right"><span className={`connection-chip ${apiStatus==='Backend unavailable'?'disconnected':''}`}><i/>{apiStatus}</span><span className="top-avatar">DR</span></div></header>
      <AnimatePresence mode="wait">
        {view==='dashboard'&&<motion.section key="dashboard" className="page-content" initial={{opacity:0,y:12}} animate={{opacity:1,y:0}} exit={{opacity:0,y:-8}}>
          <div className="welcome-row"><div><span className="eyebrow light-eyebrow">LOCAL SCREENING WORKSPACE</span><h1>Good day. Ready to screen?</h1><p>Review recent activity or start a new retinal image assessment.</p></div><button className="button button-emerald" onClick={resetScan}><ScanEye size={16}/> Start new scan</button></div>
          {apiStatus==='Backend unavailable'&&<div className="error-banner"><CircleHelp size={17}/><span><b>Local inference engine is not responding.</b> Close and reopen DRScan. If this continues, reinstall the standalone Windows app.</span></div>}
          <div className="dash-stats"><StatCard icon={History} label="Total scans" value={history.length} tone="mint"/><StatCard icon={HeartPulse} label="Referable scans" value={history.filter(x=>x.referable).length} tone="amber"/><StatCard icon={BadgeCheck} label="Latest scan" value={history[0]?.date?new Date(history[0].date).toLocaleDateString():'—'} tone="blue"/></div>
          <div className="dashboard-grid"><article className="card-surface recent-card"><div className="subheading"><div><h2>Recent scans</h2><p>Your latest local screening activity</p></div><button className="text-button" onClick={()=>{setView('history');loadHistory()}}>View history <ArrowRight size={14}/></button></div>{history.length===0?<div className="empty-state"><span className="empty-icon"><FileImage/></span><b>No scans yet</b><p>Your saved scans will appear here.</p><button className="button button-outline small-button" onClick={resetScan}>Run first scan</button></div>:<div className="recent-list">{history.slice(0,5).map(item=><button className="recent-row recent-row-button" key={item.id} onClick={()=>openHistoryItem(item.id)}><span className="patient-avatar">{(item.patient_name||'P').slice(0,1).toUpperCase()}</span><div className="recent-person"><b>{item.patient_name||'Patient'}</b><small>{item.patient_id||`Scan #${item.id}`} · {item.date?new Date(item.date).toLocaleString():''}</small></div><SeverityBadge grade={item.grade}/><span className="recent-confidence">{item.confidence_percent}%</span></button>)}</div>}</article><article className="card-surface quick-card"><span className="icon-tile mint"><ScanEye/></span><span className="eyebrow light-eyebrow">QUICK START</span><h2>Screen a retinal image</h2><p>Upload a fundus photograph to receive a five-grade model estimate, quality check, and visual explanation.</p><button className="button button-emerald" onClick={resetScan}>Start a new scan <ArrowRight size={15}/></button><div className="quick-note"><LockKeyhole size={14}/> Images and scan history stay local to this device.</div></article></div>
        </motion.section>}
        {view==='new-scan'&&<motion.section key="new-scan" className="page-content" initial={{opacity:0,y:12}} animate={{opacity:1,y:0}} exit={{opacity:0,y:-8}}><div className="page-title"><span className="eyebrow light-eyebrow">NEW ASSESSMENT</span><h1>Start a retinal screening</h1><p>Add patient details, then upload a clear fundus photograph.</p></div>{error&&<div className="error-banner"><CircleHelp size={17}/>{error}</div>}<form className="scan-form-grid" onSubmit={submitScan}><div className="card-surface patient-form"><div className="subheading"><div><h2>Patient details</h2><p>These details are stored with the scan in local history.</p></div><span className="form-optional">OPTIONAL</span></div><label>Patient ID<input value={patient.patient_id} onChange={e=>setPatient({...patient,patient_id:e.target.value})} placeholder="e.g. DR-2048"/></label><label>Patient name<input value={patient.patient_name} onChange={e=>setPatient({...patient,patient_name:e.target.value})} placeholder="Enter patient name"/></label><label>Age<input type="number" min="0" max="120" value={patient.age} onChange={e=>setPatient({...patient,age:e.target.value})} placeholder="Age in years"/></label><div className="privacy-note"><LockKeyhole size={15}/><span>Patient information remains on this device and is sent only to the local DRScan service.</span></div></div><div className="card-surface upload-panel"><div className="subheading"><div><h2>Fundus image</h2><p>PNG or JPEG retinal photograph</p></div><span className="form-optional">REQUIRED</span></div><input ref={fileRef} type="file" accept="image/png,image/jpeg,image/jpg" hidden onChange={e=>{setFile(e.target.files?.[0]||null);setError('')}}/>{imageUrl?<div className="upload-preview"><img src={imageUrl} alt="Selected retinal image"/><div className="preview-actions"><span><Check size={13}/>{file?.name}</span><div><button type="button" onClick={()=>{if(fileRef.current){fileRef.current.value='';fileRef.current.click()}}}>Replace</button><button type="button" onClick={removeSelectedImage}>Remove</button></div></div></div>:<button type="button" className="dropzone" onClick={()=>fileRef.current?.click()}><span className="drop-icon"><ImagePlus size={24}/></span><b>Choose an image to upload</b><small>Browse your files or drag and drop here</small><span className="drop-button"><Upload size={14}/> Browse files</span><em>PNG or JPG · Retinal/fundus images only</em></button>}<div className="quality-hint"><BadgeCheck size={15}/><span>For a reliable screening, use a focused, evenly lit retinal photograph.</span></div><button type="submit" disabled={busy||!file} className="button button-emerald submit-scan">Analyze retinal image <ArrowRight size={16}/></button></div></form></motion.section>}
        {view==='analyzing'&&<motion.section key="analyzing" className="analyzing-page" initial={{opacity:0}} animate={{opacity:1}} exit={{opacity:0}}><div className="analyze-pulse"><ScanEye size={35}/></div><span className="eyebrow light-eyebrow">AI SCREENING IN PROGRESS</span><h1>Analyzing retinal image…</h1><p>Checking image quality, grading severity, and creating a visual explanation.</p><div className="analyze-progress"><i/></div><span className="analyze-status"><LoaderCircle size={14}/> Processing locally on your DRScan device</span></motion.section>}
        {view==='result'&&result&&<motion.section key="result" className="page-content" initial={{opacity:0,y:12}} animate={{opacity:1,y:0}} exit={{opacity:0,y:-8}}><div className="page-title result-title"><div><span className="eyebrow light-eyebrow">ASSESSMENT COMPLETE · SCAN #{result.scan_id}</span><h1>Screening result</h1><p>{patient.patient_name||'Patient'}{patient.patient_id?` · ${patient.patient_id}`:''}</p></div><button className="button button-outline" onClick={()=>setView('dashboard')}><ArrowLeft size={15}/> Dashboard</button></div><ResultView result={result} imageUrl={imageUrl} patient={patient} onNewScan={resetScan}/></motion.section>}
        {view==='history'&&<motion.section key="history" className="page-content" initial={{opacity:0,y:12}} animate={{opacity:1,y:0}} exit={{opacity:0,y:-8}}><div className="page-title"><span className="eyebrow light-eyebrow">LOCAL RECORDS</span><h1>Scan history</h1><p>Search saved screening results on this device.</p></div><article className="card-surface history-table-card">{historyError&&<div className="error-banner">{historyError}</div>}<div className="history-toolbar"><div className="search-field"><Search size={16}/><input placeholder="Search patient, ID, or grade" value={search} onChange={e=>setSearch(e.target.value)}/></div><div className="history-actions">{history.length>0&&<button className="button button-outline small-button clear-history-button" disabled={clearingHistory} onClick={clearHistory}><Delete size={15}/>{clearingHistory?'Clearing…':'Clear history'}</button>}<button className="button button-outline small-button" onClick={()=>{loadHistory();loadHealth()}}><Activity size={15}/> Refresh</button></div></div><div className="history-table"><div className="history-head"><span>Patient</span><span>Date</span><span>Grade</span><span>Confidence</span><span>Referral</span></div>{filteredHistory.map(item=><button type="button" className="history-row history-row-button" key={item.id} onClick={()=>openHistoryItem(item.id)} aria-label={`Open scan details for ${item.patient_name||`scan ${item.id}`}`}><div className="table-patient"><span className="patient-avatar">{(item.patient_name||'P').slice(0,1).toUpperCase()}</span><span><b>{item.patient_name||'Patient'}</b><small>{item.patient_id||`Scan #${item.id}`}</small></span></div><span>{item.date?new Date(item.date).toLocaleString():''}</span><span><SeverityBadge grade={item.grade}/></span><b>{item.confidence_percent}%</b><span className={`referable-pill ${item.referable?'is-referable':''}`}>{item.referable?'Referable':'Routine'}</span></button>)}{filteredHistory.length===0&&<div className="empty-state"><span className="empty-icon"><History/></span><b>{search?'No matching scans':'No saved scans'}</b><p>{search?'Try a different patient name, ID, or grade.':'Completed scans will be listed here.'}</p></div>}</div></article></motion.section>}
        {view==='history-detail'&&(historyLoading?<section className="page-content"><div className="page-title"><span className="eyebrow light-eyebrow">LOCAL RECORD</span><h1>Loading scan details…</h1></div></section>:historyDetail?<HistoryDetail scan={historyDetail} onBack={()=>{setView('history');loadHistory()}}/>:<section className="page-content"><div className="error-banner">{historyError||'Select a scan from history to open its full details.'}</div><button className="button button-outline" onClick={()=>setView('history')}>Back to history</button></section>)}
        {view==='settings'&&<motion.section key="settings" className="page-content" initial={{opacity:0,y:12}} animate={{opacity:1,y:0}} exit={{opacity:0,y:-8}}><div className="page-title"><span className="eyebrow light-eyebrow">PREFERENCES & CONNECTION</span><h1>Settings</h1><p>Choose your display theme and check the local inference engine.</p></div><article className="card-surface appearance-card"><div className="appearance-heading"><span className="icon-tile mint"><Sun size={18}/></span><div><h2>Appearance</h2><p>Choose a comfortable theme for the DRScan workspace.</p></div></div><div className="theme-options"><button aria-pressed={theme==='system'} className={theme==='system'?'selected':''} onClick={()=>setTheme('system')}><Activity size={17}/><span>Use device setting</span></button><button aria-pressed={theme==='light'} className={theme==='light'?'selected':''} onClick={()=>setTheme('light')}><Sun size={17}/><span>Light</span></button><button aria-pressed={theme==='dark'} className={theme==='dark'?'selected':''} onClick={()=>setTheme('dark')}><Moon size={17}/><span>Dark</span></button></div></article><article className="card-surface settings-card"><span className="icon-tile mint"><Wifi/></span><div className="settings-copy"><h2>Local inference</h2><p>DRScan runs its bundled EfficientNet-B0 model on this computer using the CPU.</p><div className={`settings-health ${apiStatus==='Backend unavailable'?'offline':''}`}><span className="status-dot"/><div><b>{apiStatus}</b><small>Private local processing · CPU only</small></div><button className="button button-outline small-button" onClick={()=>{loadHealth();loadHistory()}}>Check status</button></div><p className="settings-note"><LockKeyhole size={14}/> No Python environment or NVIDIA GPU is required for the Windows installer.</p></div></article><div className="settings-disclaimer"><ShieldCheck size={18}/><p><b>Screening support only.</b> {DISCLAIMER}</p></div></motion.section>}
      </AnimatePresence>
    </main>
  </div>
}

export default App
