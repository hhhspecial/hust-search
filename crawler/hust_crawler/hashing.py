import hashlib
import re

from lxml import etree, html

_DOM_ID = re.compile(r"\s*view-dom-id-\w+")


def content_hash(body, doc_type):
    """SHA-256 nội dung chuẩn hóa: HTML bỏ script/style/comment, tệp khác băm bytes."""
    if doc_type == "html":
        body = _strip_hidden(body)
    return hashlib.sha256(body).hexdigest()


def _strip_hidden(body):
    try:
        doc = html.document_fromstring(body)
    except (etree.ParserError, ValueError):
        return body
    for el in doc.xpath("//script|//style|//comment()"):
        if el.getparent() is not None:  # comment ngoài thẻ gốc không có cha và không được in ra
            el.drop_tree()
    # Drupal đổi các phần này mỗi lần tải dù nội dung không đổi
    for el in doc.xpath("//input[@name='form_build_id' or @name='form_token'"
                        " or @name='__VIEWSTATE' or @name='__EVENTVALIDATION']"
                        "|//img[contains(@src, 'DXCache=')]"
                        "|//*[contains(concat(' ', normalize-space(@class)), ' views_slideshow')"
                        " or contains(concat(' ', normalize-space(@class)), ' views-slideshow')]"
                        "|//img[contains(@src, 'second=cronjobs')]"
                        "|//link[@rel='stylesheet']"):
        if el.getparent() is not None:
            el.drop_tree()
    for el in doc.xpath("//*[contains(@class, 'view-dom-id-')]"):
        el.set("class", _DOM_ID.sub("", el.get("class")))
    return html.tostring(doc)
