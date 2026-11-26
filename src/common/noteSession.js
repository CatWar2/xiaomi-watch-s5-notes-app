var currentNote = null

export default {
  set(note) {
    currentNote = note || null
  },
  get() {
    return currentNote
  }
}
