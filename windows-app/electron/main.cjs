const { app, BrowserWindow, dialog, Menu } = require('electron')
const path = require('node:path')
const { spawn } = require('node:child_process')

let mainWindow
let backendProcess
let shuttingDown = false
const isDev = !app.isPackaged
const developmentRoot = path.resolve(__dirname, '..', '..')
const backendPort = app.isPackaged ? 18765 : 8000
process.env.DRSCAN_API_PORT = String(backendPort)

function findProjectRoot() {
  if (isDev) return developmentRoot
  const candidates = [
    process.env.DRSCAN_PROJECT_ROOT,
    path.join(app.getPath('home'), 'Desktop', 'DRScan'),
    path.join(app.getPath('home'), 'OneDrive', 'Desktop', 'DRScan'),
  ].filter(Boolean)
  return candidates.find((candidate) =>
    require('node:fs').existsSync(path.join(candidate, 'backend', 'main.py')) &&
    require('node:fs').existsSync(path.join(candidate, 'venv', 'Scripts', 'python.exe')) &&
    require('node:fs').existsSync(path.join(candidate, 'models', 'drscan_effnet_b0.pth')),
  )
}

function pythonExecutable() {
  const root = findProjectRoot()
  return root ? path.join(root, 'venv', 'Scripts', 'python.exe') : ''
}

function backendCwd() {
  return findProjectRoot() || process.resourcesPath
}

async function waitForBackend(timeoutMs = 90000, port = 8000) {
  const deadline = Date.now() + timeoutMs
  while (Date.now() < deadline) {
    if (backendProcess && backendProcess.exitCode !== null) {
      throw new Error(`Backend exited with code ${backendProcess.exitCode}`)
    }
    try {
      const response = await fetch(`http://127.0.0.1:${port}/health`, { signal: AbortSignal.timeout(1800) })
      if (response.ok) return await response.json()
    } catch (_) {}
    await new Promise((resolve) => setTimeout(resolve, 700))
  }
  throw new Error('The backend did not become ready within 90 seconds.')
}

async function startBackend() {
  if (app.isPackaged) {
    const backendExe = path.join(process.resourcesPath, 'drscan-backend', 'drscan-backend.exe')
    if (!require('node:fs').existsSync(backendExe)) {
      throw new Error('The bundled DRScan inference engine is missing. Reinstall DRScan using the latest installer.')
    }
    const historyDb = path.join(app.getPath('userData'), 'history.sqlite3')
    if (!require('node:fs').existsSync(historyDb)) {
      const oldDbCandidates = [
        path.join(app.getPath('home'), 'Desktop', 'DRScan', 'backend', 'drscan_history.sqlite3'),
        path.join(app.getPath('home'), 'OneDrive', 'Desktop', 'DRScan', 'backend', 'drscan_history.sqlite3'),
      ]
      const oldDb = oldDbCandidates.find((candidate) => require('node:fs').existsSync(candidate))
      if (oldDb) require('node:fs').copyFileSync(oldDb, historyDb)
    }
    backendProcess = spawn(backendExe, [], {
      cwd: path.dirname(backendExe),
      windowsHide: true,
      stdio: 'ignore',
      env: { ...process.env, DRSCAN_DB_PATH: historyDb, DRSCAN_PORT: String(backendPort) },
    })
    backendProcess.on('error', (error) => console.error('Could not start the bundled DRScan engine:', error))
    return waitForBackend(90000, backendPort)
  }
  const python = pythonExecutable()
  if (!python) throw new Error('Could not find Desktop\\DRScan with backend, model, and venv. Set DRSCAN_PROJECT_ROOT if you moved the project folder.')
  backendProcess = spawn(python, ['-m', 'uvicorn', 'backend.main:app', '--host', '127.0.0.1', '--port', '8000'], {
    cwd: backendCwd(),
    windowsHide: true,
    stdio: 'ignore',
    env: { ...process.env, PYTHONUNBUFFERED: '1' },
  })
  backendProcess.on('error', (error) => console.error('Could not start the DRScan backend:', error))
  return waitForBackend()
}

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1440,
    height: 940,
    minWidth: 1050,
    minHeight: 720,
    backgroundColor: '#f8faf9',
    show: false,
    autoHideMenuBar: true,
    title: 'DRScan',
    icon: path.join(__dirname, '..', 'assets', 'icon.png'),
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  })
  mainWindow.setMenuBarVisibility(false)
  mainWindow.once('ready-to-show', () => mainWindow.show())
  if (isDev) mainWindow.loadURL('http://127.0.0.1:5173')
  else mainWindow.loadFile(path.join(__dirname, '..', 'dist', 'index.html'))
}

async function boot() {
  try {
    const health = await startBackend()
    console.log(`DRScan backend ready (${health.device || 'device unknown'})`)
  } catch (error) {
    await dialog.showMessageBox({
      type: 'error',
      title: 'DRScan backend unavailable',
      message: 'DRScan could not start its local Python service.',
      detail: `${error.message}\n\nCheck that the project venv and model file are present, then restart DRScan.`,
    })
  }
  createWindow()
}

function stopBackend() {
  if (!backendProcess || backendProcess.killed) return
  backendProcess.kill()
  setTimeout(() => {
    if (backendProcess && backendProcess.exitCode === null) {
      spawn('taskkill', ['/pid', String(backendProcess.pid), '/t', '/f'], { windowsHide: true, stdio: 'ignore' })
    }
  }, 2500).unref()
}

app.whenReady().then(() => {
  Menu.setApplicationMenu(null)
  return boot()
})
app.on('window-all-closed', () => app.quit())
app.on('before-quit', (event) => {
  if (shuttingDown) return
  shuttingDown = true
  if (backendProcess && backendProcess.exitCode === null) {
    event.preventDefault()
    stopBackend()
    const forceExit = setTimeout(() => app.exit(0), 3500)
    forceExit.unref()
    backendProcess.once('exit', () => app.exit(0))
  }
})

