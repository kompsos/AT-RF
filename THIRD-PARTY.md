# Other people's work in AT/RF

| What | Used for | License |
| --- | --- | --- |
| [Sedna](https://github.com/fnuecke/sedna) 5.4.1 by Florian Nücke | The emulated processor and devices. Inside the mod jar, unchanged. | MIT |
| [Ceres](https://github.com/fnuecke/ceres) 0.0.7 by Florian Nücke | Library that Sedna needs. Inside the mod jar, unchanged. | MIT |
| [Ponder](https://github.com/Creators-of-Create/Ponder) 1.0.92 by the Create Team | Shows the animated explanations. Inside the mod jar, unchanged. | MIT, text below |
| [Flywheel](https://github.com/Engine-Room/Flywheel) 1.0.7 by Jozufozu | Library that Ponder needs. Inside the mod jar, unchanged. | MIT, text below |
| Linux 6.6.32, BusyBox and the other programs on the Minestone disk | The operating system. Taken from [sedna-buildroot](https://github.com/fnuecke/buildroot) 0.2.12, then changed by `minestone/build.sh` and `minestone/overlay`. | GPL-2.0 for Linux and BusyBox. The other programs keep their own licenses. |
| [minimp3](https://github.com/lieff/minimp3) by lieff | Reads MP3 files: `Mp3.java` is a Java version of it, and `towav` in Minestone uses it with one small change. | CC0 1.0 (public domain) |
| [stb_vorbis](https://github.com/nothings/stb) by Sean Barrett | Reads OGG files in `towav`. Unchanged. | Public domain or MIT |
| [dr_flac](https://github.com/mackron/dr_libs) by David Reid | Reads FLAC files in `towav`. Unchanged. | Public domain or MIT-0 |
| [Spleen](https://github.com/fcambus/spleen) 2.3.0 by Frederic Cambus | The letters on the monitor. | BSD 2-Clause, text below |

The license texts of Linux, BusyBox and the other programs are in `minestone/licenses`, and in `META-INF/licenses` in
the mod file.

Their source code is attached to the [release called "Minestone source"](https://github.com/kompsos/AT-RF/releases/tag/minestone-source)
on GitHub: the exact versions, with the build recipe and patches of sedna-buildroot 0.2.12. What AT/RF changes and adds
is in the `minestone` folder of this repository.

## Spleen license

Copyright (c) 2018-2026, Frederic Cambus
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

  * Redistributions of source code must retain the above copyright
    notice, this list of conditions and the following disclaimer.

  * Redistributions in binary form must reproduce the above copyright
    notice, this list of conditions and the following disclaimer in the
    documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS
BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
POSSIBILITY OF SUCH DAMAGE.

## Ponder license

MIT License

Copyright (c) 2022 The Create Team

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Flywheel license

Copyright (c) 2021-2024 Jozufozu

Permission is hereby granted, free of charge, to any person obtaining
a copy of this software and associated documentation files (the
"Software"), to deal in the Software without restriction, including
without limitation the rights to use, copy, modify, merge, publish,
distribute, sublicense, and/or sell copies of the Software, and to
permit persons to whom the Software is furnished to do so, subject to
the following conditions:

The above copyright notice and this permission notice shall be
included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE
LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION
OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION
WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
