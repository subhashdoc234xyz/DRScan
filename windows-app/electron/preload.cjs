const { contextBridge } = require('electron')

contextBridge.exposeInMainWorld('drscanDesktop', {
  isElectron: true,
  apiBaseUrl: 'http://127.0.0.1:8000',
})
