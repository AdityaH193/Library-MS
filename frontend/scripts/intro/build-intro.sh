#!/bin/sh
# ALORA intro master v2: one continuous push-in, a bespoke masked transition per cut.
# 33.6s @ 1920x1080/24fps, no text. Timings mirror frontend/src/components/auth/introTimeline.js.
set -e
FF="/c/Users/Anusha/AppData/Local/Programs/Python/Python314/Lib/site-packages/imageio_ffmpeg/binaries/ffmpeg-win-x86_64-v7.1.exe"
R="/c/Users/Anusha/OneDrive/Desktop/Library_Management/backend/reference"
# This directory: holds glow.png (end-frame plate) and receives the verification sheet.
S="$(cd "$(dirname "$0")" && pwd)"
VID="$S/../../public/alora/video"
OUT="$VID/alora-intro-1080.mp4"

GRADE="hue=s=0.12,colorchannelmixer=rr=1.0:gg=0.74:bb=0.56,curves=all='0/0 0.12/0.03 0.45/0.30 0.85/0.74 1/0.86',colorbalance=rh=-0.04:gh=0.02:bh=0.07,vignette=PI/4.2"
NORM="fps=24,format=yuv420p,setsar=1,settb=AVTB"
UP="scale=3840:2160:force_original_aspect_ratio=increase:flags=lanczos,crop=3840:2160"
COVER="scale=1920:1080:force_original_aspect_ratio=increase,crop=1920:1080"
ZP="d=1:s=1920x1080:fps=24"

# ---- Transition masks (xfade custom). xfade's P runs 1->0, so q = 1-P runs 0->1. ----
Q='(1-P)'
SMOOTH="($Q*$Q*(3-2*$Q))"
EASEIN="($Q*$Q)"
# Scale a sample toward black without tinting chroma (8-bit yuv: chroma neutral = 128).
dk(){ echo "if(eq(PLANE\,0)\,($1)*$2\,128+(($1)-128)*$2)"; }

# T1 library -> spines: B opens through a soft iris at the shelf the camera is pushing into.
m1="clip((($SMOOTH*1.45-0.25)-hypot((X/W-0.5)*1.778\,Y/H-0.42))/0.3\,0\,1)"
T1="B*$m1+A*(1-$m1)"

# T2 spines -> candle book: a dark foreground shelf upright passes the lens in the pan's direction.
E2="(1.3-1.75*$SMOOTH)"
U2="(X/W+(Y/H-0.5)*0.10)"
m2="clip(($U2-$E2)/0.22\,0\,1)"
T2=$(dk "B*$m2+A*(1-$m2)" "(1-0.75*exp(-pow(($U2-$E2-0.11)/0.09\,2)))")

# T3 candle book -> page macro: accelerating iris out of the book itself (pulled in).
m3="clip((($EASEIN*1.5-0.18)-hypot((X/W-0.63)*1.778\,Y/H-0.66))/0.22\,0\,1)"
T3="B*$m3+A*(1-$m3)"

# T4 page macro -> quote-1 pages: a curved page edge sweeps right->left; lit curl on A, cast shadow on B.
D4="(X/W-(1.2-1.5*$SMOOTH+0.12*pow((Y/H-0.5)*2\,2)))"
m4="clip($D4/0.035+0.5\,0\,1)"
T4="clip($m4*$(dk B "(1-0.6*exp(-pow($D4/0.07\,2)))")+(1-$m4)*$(dk A "(1+0.35*exp(-pow($D4/0.04\,2)))")\,0\,255)"

# T5 quote-1 -> quote-2 pages: luma-keyed layering, the incoming bright pages surface first.
m5="if(eq(PLANE\,0)\,clip(((B/255)*0.9+2.2*$SMOOTH-1.15)/0.2\,0\,1)\,$SMOOTH)"
T5="B*$m5+A*(1-$m5)"

# T6 last pages -> darkness: dust and glow show through only where they outshine the dimming pages.
# Chroma hands over late (cubic) so the pages keep their brown until they have gone dark, not grey.
T6="if(eq(PLANE\,0)\,max(A\,B)\,A*(1-pow($SMOOTH\,3))+B*pow($SMOOTH\,3))"

# F tail: defocus ramps in from 4.2s while exposure drains from 4.4s.
K="clip((T-4.2)/2.5\,0\,1)"

"$FF" -y -hide_banner -v warning -stats \
  -loop 1 -framerate 24 -t 7 -i "$R/First.jpeg" \
  -ss 0   -t 3.6  -i "$R/11765182-uhd_3840_2160_25fps.mp4" \
  -ss 2   -t 6    -i "$R/10425839-hd_3840_2160_25fps - Copy.mp4" \
  -ss 0   -t 3.75 -i "$R/5283816-uhd_4096_2160_24fps.mp4" \
  -ss 0   -t 5.6  -i "$R/7055351-uhd_3840_2160_30fps.mp4" \
  -ss 9.5 -t 4.9  -i "$R/7055351-uhd_3840_2160_30fps.mp4" \
  -ss 3   -t 5.5  -i "$R/14948781_1920_1080_24fps.mp4" \
  -loop 1 -framerate 24 -t 5.5 -i "$S/glow.png" \
  -filter_complex "
[0:v]format=yuv420p,$UP,zoompan=z='1.10+0.55*pow(on/167\,2.2)':x='(iw-iw/zoom)*0.5':y='(ih-ih/zoom)*0.42':$ZP,eq=gamma=1.3,$GRADE,fade=in:st=0:d=2,$NORM[a];
[1:v]setpts=(PTS-STARTPTS)/0.6,$COVER,framerate=24,$UP,zoompan=z='1.0+0.22*(1-pow(1-on/143\,2))':x='(iw-iw/zoom)*0.5':y='(ih-ih/zoom)*0.5':$ZP,eq=gamma=1.3,$GRADE,$NORM[b];
[2:v]setpts=PTS-STARTPTS,$COVER,fps=24,$UP,zoompan=z='1.0+0.45*pow(on/143\,1.8)':x='(iw-iw/zoom)*0.63':y='(ih-ih/zoom)*0.66':$ZP,eq=gamma=1.15,$GRADE,$NORM[c];
[3:v]setpts=(PTS-STARTPTS)/0.75,$COVER,framerate=24,gblur=sigma=5,$UP,zoompan=z='1.0+0.20*(1-pow(1-on/119\,2))':x='(iw-iw/zoom)*0.5':y='(ih-ih/zoom)*0.5':$ZP,$GRADE,$NORM[d];
[4:v]setpts=(PTS-STARTPTS)/0.7,$COVER,framerate=24,$UP,zoompan=z='1.08+0.12*on/191':x='(iw-iw/zoom)':y='(ih-ih/zoom)*0.5':$ZP,$GRADE,$NORM[e];
[5:v]setpts=(PTS-STARTPTS)/0.7,$COVER,framerate=24,hflip,$UP,zoompan=z='1.10+0.25*pow(on/167\,1.6)':x='0':y='(ih-ih/zoom)*0.5':$ZP,$GRADE,$NORM,split[f1][f2];
[f2]gblur=sigma=14[f2b];
[f1][f2b]blend=all_expr='A*(1-$K)+B*$K',fade=out:st=4.4:d=2.6,$NORM[f];
[6:v]setpts=PTS-STARTPTS,$COVER,$GRADE,eq=brightness=-0.02,fade=out:st=0.8:d=2.8,fps=24,format=gbrp[dust];
[7:v]fade=in:st=0.6:d=3.8,fps=24,format=gbrp[glow];
[glow][dust]blend=all_mode=screen,$NORM[g];
[a][b]xfade=transition=custom:duration=1.8:offset=5.2:expr='$T1'[x1];
[x1][c]xfade=transition=custom:duration=1.3:offset=9.9:expr='$T2'[x2];
[x2][d]xfade=transition=custom:duration=1.5:offset=14.4:expr='$T3'[x3];
[x3][e]xfade=transition=custom:duration=1.1:offset=18.3:expr='$T4'[x4];
[x4][f]xfade=transition=custom:duration=2.2:offset=24.1:expr='$T5'[x5];
[x5][g]xfade=transition=custom:duration=3.0:offset=28.1:expr='$T6',noise=alls=3:allf=t,format=yuv420p[out]
" -map "[out]" -an -c:v libx264 -preset slow -crf 20 -maxrate 12M -bufsize 24M -pix_fmt yuv420p -movflags +faststart "$OUT"

# Mobile tier, same convention as the other intro clips.
"$FF" -y -hide_banner -v error -i "$OUT" -vf scale=1280:720:flags=lanczos -an -c:v libx264 -preset slow -crf 23 -maxrate 5M -bufsize 10M -pix_fmt yuv420p -movflags +faststart "$VID/alora-intro-720.mp4"

# Verification: 6 frames across each transition.
sel=""
for t in "5.2 1.8" "9.9 1.3" "14.4 1.5" "18.3 1.1" "24.1 2.2" "28.1 3.0"; do
  set -- $t
  for f in -0.1 0.2 0.4 0.6 0.8 1.1; do
    n=$(python -c "print(round(($1+$2*$f)*24))"); sel="$sel+eq(n\,$n)"
  done
done
"$FF" -v error -y -i "$OUT" -vf "select='${sel#+}',scale=320:-2,tile=6x6" -frames:v 1 -vsync vfr "$S/transitions-v2.jpg"
ls -la "$VID"/alora-intro-*
echo built
