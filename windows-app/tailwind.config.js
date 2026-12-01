/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: { extend: { colors: { emerald: { brand: '#059669', deep: '#047857', pale: '#D1FAE5' } }, fontFamily: { sans: ['Inter', 'sans-serif'] } } },
  plugins: [],
}
