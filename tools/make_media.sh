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
python3 tools/make_photos.py
