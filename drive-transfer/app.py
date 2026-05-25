import os
import re
import json
import queue
import threading
import time
from flask import Flask, render_template, request, jsonify, Response, session
from google.oauth2.credentials import Credentials
from google_auth_oauthlib.flow import Flow
from googleapiclient.discovery import build
from googleapiclient.errors import HttpError

app = Flask(__name__)
app.secret_key = os.urandom(24)

SCOPES = ['https://www.googleapis.com/auth/drive']
CLIENT_SECRETS_FILE = 'credentials.json'

# Store active transfer jobs
transfer_jobs = {}

def extract_drive_id(url):
    """Extract file/folder ID from Google Drive URL."""
    patterns = [
        r'/folders/([a-zA-Z0-9_-]+)',
        r'/file/d/([a-zA-Z0-9_-]+)',
        r'id=([a-zA-Z0-9_-]+)',
        r'^([a-zA-Z0-9_-]{25,})$',
    ]
    url = url.strip()
    for pattern in patterns:
        match = re.search(pattern, url)
        if match:
            return match.group(1)
    return None

def get_drive_service(credentials_dict):
    creds = Credentials(**credentials_dict)
    return build('drive', 'v3', credentials=creds)

def get_item_info(service, item_id):
    try:
        return service.files().get(
            fileId=item_id,
            fields='id,name,mimeType,size'
        ).execute()
    except HttpError as e:
        return None

def list_folder_contents(service, folder_id):
    items = []
    page_token = None
    while True:
        response = service.files().list(
            q=f"'{folder_id}' in parents and trashed=false",
            fields='nextPageToken,files(id,name,mimeType,size)',
            pageToken=page_token,
            pageSize=1000
        ).execute()
        items.extend(response.get('files', []))
        page_token = response.get('nextPageToken')
        if not page_token:
            break
    return items

def count_items(service, folder_id, progress_queue, job_id):
    """Recursively count total items to copy."""
    total = 0
    try:
        items = list_folder_contents(service, folder_id)
        for item in items:
            total += 1
            if item['mimeType'] == 'application/vnd.google-apps.folder':
                total += count_items(service, item['id'], progress_queue, job_id)
    except Exception:
        pass
    return total

def copy_file(service, file_id, parent_id, file_name):
    body = {'name': file_name, 'parents': [parent_id]}
    return service.files().copy(fileId=file_id, body=body, fields='id,name').execute()

def create_folder(service, name, parent_id):
    body = {
        'name': name,
        'mimeType': 'application/vnd.google-apps.folder',
        'parents': [parent_id]
    }
    return service.files().create(body=body, fields='id,name').execute()

def copy_folder_recursive(service, src_id, dst_parent_id, folder_name, progress_queue, job_id, counter):
    new_folder = create_folder(service, folder_name, dst_parent_id)
    items = list_folder_contents(service, src_id)

    for item in items:
        if transfer_jobs.get(job_id, {}).get('cancelled'):
            progress_queue.put({'type': 'cancelled', 'message': 'Đã huỷ transfer'})
            return

        try:
            if item['mimeType'] == 'application/vnd.google-apps.folder':
                progress_queue.put({
                    'type': 'progress',
                    'message': f'Đang copy thư mục: {item["name"]}',
                    'current': counter[0],
                    'total': counter[1]
                })
                copy_folder_recursive(service, item['id'], new_folder['id'], item['name'], progress_queue, job_id, counter)
            else:
                progress_queue.put({
                    'type': 'progress',
                    'message': f'Đang copy file: {item["name"]}',
                    'current': counter[0],
                    'total': counter[1]
                })
                copy_file(service, item['id'], new_folder['id'], item['name'])

            counter[0] += 1
            progress_queue.put({
                'type': 'progress',
                'message': f'Đã copy: {item["name"]}',
                'current': counter[0],
                'total': counter[1],
                'percent': int((counter[0] / max(counter[1], 1)) * 100)
            })
        except HttpError as e:
            error_msg = str(e)
            progress_queue.put({
                'type': 'error',
                'message': f'Lỗi copy "{item["name"]}": {error_msg}',
                'current': counter[0],
                'total': counter[1]
            })
        except Exception as e:
            progress_queue.put({
                'type': 'error',
                'message': f'Lỗi không xác định với "{item["name"]}": {str(e)}',
                'current': counter[0],
                'total': counter[1]
            })

def run_transfer(job_id, src_id, dst_id, credentials_dict):
    progress_queue = transfer_jobs[job_id]['queue']
    try:
        service = get_drive_service(credentials_dict)

        src_info = get_item_info(service, src_id)
        dst_info = get_item_info(service, dst_id)

        if not src_info:
            progress_queue.put({'type': 'fatal', 'message': 'Không tìm thấy nguồn. Kiểm tra quyền truy cập hoặc link.'})
            return
        if not dst_info:
            progress_queue.put({'type': 'fatal', 'message': 'Không tìm thấy đích. Kiểm tra quyền truy cập hoặc link.'})
            return

        progress_queue.put({'type': 'info', 'message': f'Nguồn: {src_info["name"]}'})
        progress_queue.put({'type': 'info', 'message': f'Đích: {dst_info["name"]}'})
        progress_queue.put({'type': 'info', 'message': 'Đang đếm số lượng file...'})

        is_folder = src_info['mimeType'] == 'application/vnd.google-apps.folder'

        if is_folder:
            total = count_items(service, src_id, progress_queue, job_id)
            progress_queue.put({'type': 'info', 'message': f'Tổng số items: {total}', 'total': total})
            counter = [0, total]
            copy_folder_recursive(service, src_id, dst_id, src_info['name'], progress_queue, job_id, counter)
        else:
            counter = [0, 1]
            progress_queue.put({'type': 'info', 'message': f'Đang copy file: {src_info["name"]}', 'total': 1})
            copy_file(service, src_id, dst_id, src_info['name'])
            counter[0] = 1
            progress_queue.put({
                'type': 'progress',
                'message': f'Đã copy: {src_info["name"]}',
                'current': 1,
                'total': 1,
                'percent': 100
            })

        if not transfer_jobs.get(job_id, {}).get('cancelled'):
            progress_queue.put({'type': 'done', 'message': f'Hoàn thành! Đã copy {counter[0]}/{counter[1]} items.'})

    except HttpError as e:
        progress_queue.put({'type': 'fatal', 'message': f'Lỗi Google Drive API: {e}'})
    except Exception as e:
        progress_queue.put({'type': 'fatal', 'message': f'Lỗi hệ thống: {str(e)}'})
    finally:
        transfer_jobs[job_id]['running'] = False


@app.route('/')
def index():
    return render_template('index.html')

@app.route('/auth')
def auth():
    if not os.path.exists(CLIENT_SECRETS_FILE):
        return jsonify({'error': 'Chưa có file credentials.json. Xem hướng dẫn setup.'}), 400

    flow = Flow.from_client_secrets_file(
        CLIENT_SECRETS_FILE,
        scopes=SCOPES,
        redirect_uri=request.url_root.rstrip('/') + '/callback'
    )
    auth_url, state = flow.authorization_url(
        access_type='offline',
        include_granted_scopes='true',
        prompt='consent'
    )
    session['oauth_state'] = state
    return jsonify({'auth_url': auth_url})

@app.route('/callback')
def callback():
    if not os.path.exists(CLIENT_SECRETS_FILE):
        return 'credentials.json not found', 400

    flow = Flow.from_client_secrets_file(
        CLIENT_SECRETS_FILE,
        scopes=SCOPES,
        state=session.get('oauth_state'),
        redirect_uri=request.url_root.rstrip('/') + '/callback'
    )
    flow.fetch_token(authorization_response=request.url)
    creds = flow.credentials
    session['credentials'] = {
        'token': creds.token,
        'refresh_token': creds.refresh_token,
        'token_uri': creds.token_uri,
        'client_id': creds.client_id,
        'client_secret': creds.client_secret,
        'scopes': list(creds.scopes) if creds.scopes else SCOPES
    }
    return render_template('callback.html')

@app.route('/auth/status')
def auth_status():
    if 'credentials' in session:
        return jsonify({'authenticated': True})
    return jsonify({'authenticated': False})

@app.route('/auth/logout', methods=['POST'])
def logout():
    session.pop('credentials', None)
    return jsonify({'ok': True})

@app.route('/transfer/start', methods=['POST'])
def start_transfer():
    if 'credentials' not in session:
        return jsonify({'error': 'Chưa đăng nhập Google Drive'}), 401

    data = request.get_json()
    src_url = data.get('src', '').strip()
    dst_url = data.get('dst', '').strip()

    if not src_url or not dst_url:
        return jsonify({'error': 'Vui lòng nhập cả link nguồn và link đích'}), 400

    src_id = extract_drive_id(src_url)
    dst_id = extract_drive_id(dst_url)

    if not src_id:
        return jsonify({'error': 'Link nguồn không hợp lệ. Hãy copy link từ Google Drive.'}), 400
    if not dst_id:
        return jsonify({'error': 'Link đích không hợp lệ. Hãy copy link từ Google Drive.'}), 400

    job_id = f"job_{int(time.time() * 1000)}"
    q = queue.Queue()
    transfer_jobs[job_id] = {
        'queue': q,
        'running': True,
        'cancelled': False
    }

    thread = threading.Thread(
        target=run_transfer,
        args=(job_id, src_id, dst_id, session['credentials']),
        daemon=True
    )
    thread.start()

    return jsonify({'job_id': job_id})

@app.route('/transfer/cancel/<job_id>', methods=['POST'])
def cancel_transfer(job_id):
    if job_id in transfer_jobs:
        transfer_jobs[job_id]['cancelled'] = True
        return jsonify({'ok': True})
    return jsonify({'error': 'Job không tồn tại'}), 404

@app.route('/transfer/stream/<job_id>')
def stream_progress(job_id):
    if job_id not in transfer_jobs:
        return jsonify({'error': 'Job không tồn tại'}), 404

    def generate():
        job = transfer_jobs[job_id]
        q = job['queue']
        while job['running'] or not q.empty():
            try:
                msg = q.get(timeout=1)
                yield f"data: {json.dumps(msg, ensure_ascii=False)}\n\n"
                if msg['type'] in ('done', 'fatal', 'cancelled'):
                    break
            except queue.Empty:
                yield f"data: {json.dumps({'type': 'ping'})}\n\n"

    return Response(
        generate(),
        mimetype='text/event-stream',
        headers={
            'Cache-Control': 'no-cache',
            'X-Accel-Buffering': 'no'
        }
    )

if __name__ == '__main__':
    os.environ['OAUTHLIB_INSECURE_TRANSPORT'] = '1'
    app.run(debug=False, host='0.0.0.0', port=5000, threaded=True)
