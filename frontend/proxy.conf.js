// Proxy do ng serve. Para apontar para outra porta/host do backend:
//   API_URL=http://localhost:18081 npm start
const target = process.env.API_URL || 'http://localhost:8080';

module.exports = {
  '/api': {
    target,
    secure: false,
    changeOrigin: true,
    logLevel: 'debug',
  },
};
