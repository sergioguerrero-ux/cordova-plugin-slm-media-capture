var exec = require('cordova/exec');

var SLMMediaCapture = {

    /**
     * Captura una imagen via intent/picker nativo.
     * @param {Object} options - { limit, quality }
     * Retorna: array de MediaFile [{ name, fullPath, type, size, lastModified }]
     */
    captureImage: function (options, success, error) {
        exec(success, error, 'SLMMediaCapture', 'captureImage', [options || {}]);
    },

    /**
     * Graba un video.
     * @param {Object} options - { limit, duration, quality }
     * Retorna: array de MediaFile
     */
    captureVideo: function (options, success, error) {
        exec(success, error, 'SLMMediaCapture', 'captureVideo', [options || {}]);
    },

    /**
     * Graba audio.
     * @param {Object} options - { limit, duration }
     * Retorna: array de MediaFile
     */
    captureAudio: function (options, success, error) {
        exec(success, error, 'SLMMediaCapture', 'captureAudio', [options || {}]);
    }
};

module.exports = SLMMediaCapture;
