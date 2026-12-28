set -e
mkdir -p media/Camera media/Screenshots media/Vacaciones media/Videos
i=0
for c in mandelbrot testsrc2 smptebars rgbtestsrc; do
  for n in 1 2 3 4 5 6 7 8; do
    i=$((i+1))
    d=Camera; [ $n -gt 4 ] && d=Vacaciones; [ $n -gt 7 ] && d=Screenshots
    s=1200x1600; [ $((n%3)) = 0 ] && s=1600x1200
    ffmpeg -loglevel error -y -f lavfi -i $c=size=$s -vf "hue=h=$((i*37))" -frames:v 1 media/$d/foto_$i.jpg
  done
done
for n in 1 2 3; do
  ffmpeg -loglevel error -y -f lavfi -i testsrc=size=720x1280:rate=24 -f lavfi -i sine -t 8 -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest media/Videos/video_$n.mp4
done
# video_1 con subtítulos al lado (en Latin-1, como muchos en español) y video_2 con dos pistas de audio
printf '1\n00:00:00,000 --> 00:09:00,000\nSubtítulo de prueba: año, canción, ¿qué tal?\n' | iconv -f utf-8 -t latin1 > media/Videos/video_1.srt
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=720x1280:rate=24 -f lavfi -i sine=frequency=440 -f lavfi -i sine=frequency=880 -t 8 \
  -map 0:v -map 1:a -map 2:a -c:v libx264 -pix_fmt yuv420p -c:a aac -metadata:s:a:0 language=spa -metadata:s:a:1 language=eng media/Videos/video_2.mp4
python3 tools/make_photos.py
# make_photos vuelve a crear los videos: aquí video_2 recupera sus dos pistas de audio (sin perder su fecha)
ffmpeg -loglevel error -y -i media/Videos/video_2.mp4 -f lavfi -i sine=frequency=880 -map 0:v -map 0:a:0 -map 1:a -c:v copy -c:a aac -shortest \
  -metadata:s:a:0 language=spa -metadata:s:a:1 language=eng video_2.mp4
touch -r media/Videos/video_2.mp4 video_2.mp4
mv video_2.mp4 media/Videos/video_2.mp4
