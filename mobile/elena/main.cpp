// GPL-3.0. Plain UTF-8 on stdin, little-endian rate then mono PCM16 on stdout.
#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <string>
#include "RHVoice.h"

static int rate;
static int setRate(int hz, void*) {
  if (rate) return rate == hz;
  rate = hz;
  return fwrite(&rate, 4, 1, stdout) == 1;
}
static int samples(const short* pcm, unsigned n, void*) {
  if (!rate) return 0;
  return fwrite(pcm, 2, n, stdout) == n && fflush(stdout) == 0;
}
int main(int argc, char** argv) {
  if (argc != 3) return 1;
  RHVoice_init_params init{};
  init.data_path = argv[1];
  init.config_path = argv[1];
  init.callbacks.set_sample_rate = setRate;
  init.callbacks.play_speech = samples;
  auto engine = RHVoice_new_tts_engine(&init);
  if (!engine) return 2;
  RHVoice_synth_params p{};
  p.voice_profile = "Elena";
  p.relative_rate = std::atof(argv[2]);
  p.relative_pitch = p.relative_volume = 1;
  p.punctuation_mode = RHVoice_punctuation_none;
  std::string text;
  std::getline(std::cin, text);
  if (text.empty() || text.size() > 24000) return 3;
  auto m = RHVoice_new_message(engine, text.data(), text.size(), RHVoice_message_text, &p, nullptr);
  if (!m) return 4;
  int ok = RHVoice_speak(m);
  RHVoice_delete_message(m);
  RHVoice_delete_tts_engine(engine);
  return ok && rate ? 0 : 5;
}
