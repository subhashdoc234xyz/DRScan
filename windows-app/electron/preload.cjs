const { contextBridge } = require('electron')

contextBridge.exposeInMainWorld('drscanDesktop', {
  isElectron: true,
  apiBaseUrl: `http://127.0.0.1:${process.env.DRSCAN_API_PORT || '8000'}`,
})
